package app.hms.hr_payroll.internal;

import app.hms.audit.AuditService;
import app.hms.hr_payroll.internal.PayrollSupportEntities.BankResult;
import app.hms.hr_payroll.internal.PayrollSupportEntities.JournalOutbox;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payroll batch lifecycle with maker-checker, a checksummed bank file, idempotent bank-result ingest and
 * retry batches that can never pay an employee twice for a period.
 */
@Service
public class PayrollService {
    public record BankStatement(String bankRef, UUID lineId, String status, String reason) {}

    private final HrRepositories.Batches batches;
    private final HrRepositories.Lines lines;
    private final HrRepositories.Employees employees;
    private final HrRepositories.RuleSets ruleSets;
    private final HrRepositories.BankResults bankResults;
    private final HrRepositories.Journals journals;
    private final AuditService audit;

    PayrollService(HrRepositories.Batches batches, HrRepositories.Lines lines, HrRepositories.Employees employees, HrRepositories.RuleSets ruleSets,
                   HrRepositories.BankResults bankResults, HrRepositories.Journals journals, AuditService audit) {
        this.batches = batches; this.lines = lines; this.employees = employees; this.ruleSets = ruleSets;
        this.bankResults = bankResults; this.journals = journals; this.audit = audit;
    }

    // ---- rule sets ----

    /** A platform super admin attests that the statutory parameters match current KRA / NSSF / SHA / Housing Levy notices. */
    @Transactional
    public RuleSet attest(UUID ruleSetId, String evidence) {
        var r = ruleSets.findById(ruleSetId).orElseThrow(() -> ApiException.notFound("Rule set", ruleSetId));
        if (r.isVerified()) throw ApiException.conflict("already-attested", "This rule set is already attested; create a new version instead of re-attesting");
        if (evidence == null || evidence.trim().length() < 10) throw ApiException.unprocessable("evidence-required", "Reference the notices verified against");
        r.setVerified(true);
        r.setVerifiedBy(CurrentUser.require().id());
        r.setVerifiedAt(Instant.now());
        r.setNotes(evidence);
        audit.event("PAYROLL_RULESET_ATTEST", "RuleSet").resource(ruleSetId).reason(evidence).commit();
        return r;
    }

    @Transactional(readOnly = true)
    public List<RuleSet> ruleSets() { return ruleSets.findAll(); }

    // ---- batch lifecycle ----

    @Transactional
    public PayrollBatch create(String period, String idempotencyKey) {
        var existing = batches.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) return owned(existing.get());
        var me = CurrentUser.require();
        parsePeriod(period);
        var rules = ruleSets.latestVerified(LocalDate.now())
                .orElseThrow(() -> ApiException.unprocessable("rule-set-unverified", "No attested statutory rule set; a finance approver must verify one first"));
        var staff = employees.findByFacilityIdOrderByEmployeeNo(facility()).stream().filter(e -> e.getStatus() != Employee.Status.EXITED).toList();
        if (staff.isEmpty()) throw ApiException.unprocessable("no-employees", "No payable employees");

        var b = new PayrollBatch();
        b.setId(UUID.randomUUID());
        b.setFacilityId(facility());
        b.setPeriod(period);
        b.setRuleSetId(rules.getId());
        b.setIdempotencyKey(idempotencyKey);
        b.setPreparedBy(me.id());
        BigDecimal gross = BigDecimal.ZERO, net = BigDecimal.ZERO;
        for (var e : staff) {
            var res = StatutoryEngine.compute(rules, e.getPayProfile() == Employee.PayProfile.WITH_ALLOWANCES, e.getBasicSalary(),
                    e.getAllowances().stream().map(a -> new StatutoryEngine.Allowance(a.getAmount(), a.isTaxable())).toList());
            b.getLines().add(line(e, period, res));
            gross = gross.add(res.gross());
            net = net.add(res.net());
        }
        b.setTotalGross(gross);
        b.setTotalNet(net);
        batches.save(b);   // the partial unique index rejects a second original batch for this facility/period (409 via the handler)
        audit.event("PAYROLL_BATCH_CREATE", "PayrollBatch").resource(b.getId()).reason(period).commit();
        return b;
    }

    @Transactional
    public PayrollBatch lock(UUID id) {
        var b = load(id);
        requireMaker(b);
        b.moveTo(PayrollBatch.Status.LOCKED);
        b.setLockedAt(Instant.now());
        b.setBankFile(bankFile(b));
        b.setBankFileSha256(sha256(b.getBankFile()));
        audit.event("PAYROLL_BATCH_LOCK", "PayrollBatch").resource(id).diff("DRAFT", "LOCKED sha256=" + b.getBankFileSha256()).commit();
        return b;
    }

    @Transactional
    public PayrollBatch submit(UUID id) {
        var b = load(id);
        requireMaker(b);
        b.moveTo(PayrollBatch.Status.PENDING_APPROVAL);
        b.setSubmittedAt(Instant.now());
        audit.event("PAYROLL_BATCH_SUBMIT", "PayrollBatch").resource(id).commit();
        return b;
    }

    /** Checker step. The approver must not be the preparer (also enforced by a DB check constraint). */
    @Transactional
    public PayrollBatch approve(UUID id) {
        var b = load(id);
        var me = CurrentUser.require();
        if (me.id().equals(b.getPreparedBy())) {
            audit.event("PAYROLL_BATCH_APPROVE", "PayrollBatch").resource(id).outcome("DENIED").reason("self-approval").commit();
            throw ApiException.forbidden("maker-checker", "The preparer cannot approve their own batch");
        }
        if (b.getStatus() == PayrollBatch.Status.PENDING_APPROVAL && !sha256(bankFile(b)).equals(b.getBankFileSha256())) {
            throw ApiException.conflict("bank-file-changed", "Bank file no longer matches the locked checksum");
        }
        b.moveTo(PayrollBatch.Status.SIGNED_APPROVED);
        b.setApprovedBy(me.id());
        b.setApprovedAt(Instant.now());
        if (!b.isRetry()) queueJournal(b);   // one summary journal per original batch (unique constraint)
        audit.event("PAYROLL_BATCH_APPROVE", "PayrollBatch").resource(id).diff("PENDING_APPROVAL", "SIGNED_APPROVED").commit();
        return b;
    }

    @Transactional
    public PayrollBatch reject(UUID id, String reason) {
        var b = load(id);
        if (reason == null || reason.trim().length() < 5) throw ApiException.unprocessable("reason-required", "A reason is required");
        if (CurrentUser.require().id().equals(b.getPreparedBy())) throw ApiException.forbidden("maker-checker", "The preparer cannot reject their own batch");
        b.moveTo(PayrollBatch.Status.DRAFT);
        b.setRejectedReason(reason);
        b.setBankFile(null);
        b.setBankFileSha256(null);
        audit.event("PAYROLL_BATCH_REJECT", "PayrollBatch").resource(id).reason(reason).commit();
        return b;
    }

    @Transactional
    public PayrollBatch sendToBank(UUID id) {
        var b = load(id);
        b.moveTo(PayrollBatch.Status.SENT_TO_BANK_AWAITING_DISBURSEMENT);
        b.setSentAt(Instant.now());
        // TODO: real bank transport (SFTP / bank API) behind a BankPort; the file and checksum are available to download today.
        audit.event("PAYROLL_BATCH_SEND", "PayrollBatch").resource(id).diff("SIGNED_APPROVED", "SENT").commit();
        return b;
    }

    /** Idempotent: a (line, bankRef) pair already ingested is skipped, so re-uploading a statement is harmless. */
    @Transactional
    public PayrollBatch ingestBankStatement(UUID id, List<BankStatement> statement) {
        var b = load(id);
        if (b.getStatus() != PayrollBatch.Status.SENT_TO_BANK_AWAITING_DISBURSEMENT && b.getStatus() != PayrollBatch.Status.PARTIALLY_DISBURSED
                && b.getStatus() != PayrollBatch.Status.FAILED) {
            throw ApiException.conflict("bad-state", "Batch is not awaiting bank results");
        }
        var byId = b.getLines().stream().collect(java.util.stream.Collectors.toMap(PayrollLine::getId, l -> l));
        for (var s : statement) {
            var line = byId.get(s.lineId());
            if (line == null) throw ApiException.unprocessable("unknown-line", "Line " + s.lineId() + " is not in this batch");
            if (bankResults.existsByLineIdAndBankRef(line.getId(), s.bankRef())) continue;
            var br = new BankResult();
            br.setId(UUID.randomUUID());
            br.setLineId(line.getId());
            br.setBankRef(s.bankRef());
            br.setStatus(s.status());
            br.setReason(s.reason());
            bankResults.save(br);
            switch (s.status().toUpperCase()) {
                case "SETTLED" -> settle(line, s.bankRef());
                case "FAILED" -> {
                    if (line.getBankStatus() != PayrollLine.BankStatus.SETTLED) {   // a settled line is never un-settled by a later failure
                        line.setBankStatus(PayrollLine.BankStatus.FAILED);
                        line.setFailureReason(s.reason());
                    }
                }
                default -> throw ApiException.unprocessable("bad-status", "Bank status must be SETTLED or FAILED");
            }
        }
        long settled = count(b, PayrollLine.BankStatus.SETTLED), failed = count(b, PayrollLine.BankStatus.FAILED), pending = count(b, PayrollLine.BankStatus.PENDING);
        PayrollBatch.Status target;
        if (pending > 0) target = settled + failed > 0 ? PayrollBatch.Status.PARTIALLY_DISBURSED : b.getStatus();
        else if (failed == 0) target = PayrollBatch.Status.DISBURSED;
        else target = settled == 0 ? PayrollBatch.Status.FAILED : PayrollBatch.Status.PARTIALLY_DISBURSED;
        if (target != b.getStatus()) b.moveTo(target);
        audit.event("PAYROLL_BANK_INGEST", "PayrollBatch").resource(id).diff(null, "settled=" + settled + " failed=" + failed + " pending=" + pending).commit();
        return b;
    }

    /** Creates (or returns) a batch holding only the FAILED lines, to be approved and sent like any other batch. */
    @Transactional
    public PayrollBatch createRetryBatch(UUID failedBatchId, String idempotencyKey) {
        var existing = batches.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) return owned(existing.get());
        var parent = load(failedBatchId);
        if (parent.getStatus() != PayrollBatch.Status.PARTIALLY_DISBURSED && parent.getStatus() != PayrollBatch.Status.FAILED) {
            throw ApiException.conflict("bad-state", "Only partially disbursed or failed batches can be retried");
        }
        var retry = new PayrollBatch();
        retry.setId(UUID.randomUUID());
        retry.setFacilityId(parent.getFacilityId());
        retry.setPeriod(parent.getPeriod());
        retry.setRuleSetId(parent.getRuleSetId());
        retry.setParentBatchId(parent.getId());
        retry.setIdempotencyKey(idempotencyKey);
        retry.setPreparedBy(CurrentUser.require().id());
        BigDecimal gross = BigDecimal.ZERO, net = BigDecimal.ZERO;
        for (var l : parent.getLines()) {
            boolean eligible = l.getBankStatus() == PayrollLine.BankStatus.FAILED && l.getRetriedInBatch() == null
                    && !lines.existsByEmployeeIdAndPeriodAndBankStatus(l.getEmployeeId(), l.getPeriod(), PayrollLine.BankStatus.SETTLED);
            if (!eligible) continue;
            var c = copy(l);
            retry.getLines().add(c);
            l.setRetriedInBatch(retry.getId());
            gross = gross.add(c.getGross());
            net = net.add(c.getNet());
        }
        if (retry.getLines().isEmpty()) throw ApiException.conflict("nothing-to-retry", "No failed lines are eligible for retry");
        retry.setTotalGross(gross);
        retry.setTotalNet(net);
        batches.save(retry);
        audit.event("PAYROLL_RETRY_BATCH", "PayrollBatch").resource(retry.getId()).reason("retry of " + parent.getId()).commit();
        return retry;
    }

    /** Fix bank details on a FAILED line before retrying (the employee master is updated separately by HR). */
    @Transactional
    public PayrollLine fixBankDetails(UUID lineId, String bankCode, String account) {
        var l = lines.findById(lineId).orElseThrow(() -> ApiException.notFound("Payroll line", lineId));
        if (l.getBankStatus() != PayrollLine.BankStatus.FAILED || l.getRetriedInBatch() != null) {
            throw ApiException.conflict("bad-state", "Only failed lines that are not yet retried can be corrected");
        }
        if (bankCode == null || bankCode.isBlank() || account == null || account.isBlank()) throw ApiException.badRequest("bank-required", "Bank code and account are required");
        var emp = employees.findById(l.getEmployeeId()).orElseThrow();
        if (!emp.getFacilityId().equals(facility())) throw ApiException.notFound("Payroll line", lineId);
        l.setBankCode(bankCode);
        l.setBankAccount(account);
        emp.setBankCode(bankCode);
        emp.setBankAccount(account);
        audit.event("PAYROLL_BANK_FIX", "PayrollLine").resource(lineId).reason("bank details corrected").commit();
        return l;
    }

    /** Released only when the bank has settled the line, or by an audited finance-approver override. */
    @Transactional
    public PayrollLine releasePayslip(UUID lineId, String overrideReason) {
        var l = lines.findById(lineId).orElseThrow(() -> ApiException.notFound("Payroll line", lineId));
        var emp = employees.findById(l.getEmployeeId()).orElseThrow();
        if (!emp.getFacilityId().equals(facility())) throw ApiException.notFound("Payroll line", lineId);
        if (l.getBankStatus() == PayrollLine.BankStatus.SETTLED) {
            l.setPayslipReleased(true);
            audit.event("PAYSLIP_RELEASE", "PayrollLine").resource(lineId).commit();
            return l;
        }
        var me = CurrentUser.require();
        if (!me.has(app.hms.shared.security.Role.FINANCE_APPROVER)) throw ApiException.forbidden("not-settled", "Payslips are released after bank settlement; only a finance approver can override");
        if (overrideReason == null || overrideReason.trim().length() < 10) throw ApiException.unprocessable("reason-required", "An override reason is required");
        l.setPayslipReleased(true);
        l.setReleaseOverrideBy(me.id());
        l.setReleaseOverrideReason(overrideReason);
        audit.event("PAYSLIP_RELEASE_OVERRIDE", "PayrollLine").resource(lineId).reason(overrideReason).commit();
        return l;
    }

    @Transactional(readOnly = true)
    public PayrollBatch get(UUID id) { return load(id); }

    @Transactional(readOnly = true)
    public List<PayrollBatch> list() { return batches.findByFacilityIdOrderByCreatedAtDesc(facility()); }

    /** The employee's own released payslips only. */
    @Transactional(readOnly = true)
    public List<PayrollLine> myPayslips() {
        var me = CurrentUser.require();
        var emp = employees.findByFacilityIdAndUserId(facility(), me.id()).orElseThrow(() -> ApiException.notFound("Employee record", me.id()));
        return lines.findByEmployeeIdOrderByPeriodDesc(emp.getId()).stream().filter(PayrollLine::isPayslipReleased).toList();
    }

    // ---- helpers ----

    private void settle(PayrollLine line, String bankRef) {
        if (line.getBankStatus() == PayrollLine.BankStatus.SETTLED) return;
        // Double-pay guard (the partial unique index is the final backstop): this employee/period must not already be settled elsewhere.
        if (lines.existsByEmployeeIdAndPeriodAndBankStatus(line.getEmployeeId(), line.getPeriod(), PayrollLine.BankStatus.SETTLED)) {
            throw ApiException.conflict("duplicate-payment", "Employee " + line.getEmployeeNo() + " is already settled for " + line.getPeriod() + "; investigate a duplicate bank payment");
        }
        line.setBankStatus(PayrollLine.BankStatus.SETTLED);
        line.setBankRef(bankRef);
        line.setSettledAt(Instant.now());
        line.setFailureReason(null);
    }

    private static long count(PayrollBatch b, PayrollLine.BankStatus s) { return b.getLines().stream().filter(l -> l.getBankStatus() == s).count(); }

    private void queueJournal(PayrollBatch b) {
        var o = new JournalOutbox();
        o.setId(UUID.randomUUID());
        o.setBatchId(b.getId());
        o.setIdempotencyKey("payroll-journal-" + b.getId());
        o.setPayload(JournalFactory.payload(b));
        journals.save(o);
    }

    private PayrollLine line(Employee e, String period, StatutoryEngine.Result r) {
        var l = new PayrollLine();
        l.setId(UUID.randomUUID());
        l.setPeriod(period);
        l.setEmployeeId(e.getId());
        l.setEmployeeNo(e.getEmployeeNo());
        l.setFullName(e.getFullName());
        l.setPayProfile(e.getPayProfile().name());
        l.setBasic(r.basic()); l.setAllowances(r.allowances()); l.setGross(r.gross());
        l.setNssf(r.nssf()); l.setShif(r.shif()); l.setAhl(r.ahl());
        l.setTaxablePay(r.taxablePay()); l.setTaxCharged(r.taxCharged()); l.setPersonalRelief(r.personalRelief());
        l.setPaye(r.paye()); l.setNet(r.net()); l.setEmployerNssf(r.employerNssf()); l.setEmployerAhl(r.employerAhl());
        l.setBankCode(e.getBankCode());
        l.setBankAccount(e.getBankAccount());
        return l;
    }

    private PayrollLine copy(PayrollLine s) {
        var l = new PayrollLine();
        l.setId(UUID.randomUUID());
        l.setPeriod(s.getPeriod()); l.setEmployeeId(s.getEmployeeId()); l.setEmployeeNo(s.getEmployeeNo()); l.setFullName(s.getFullName());
        l.setPayProfile(s.getPayProfile()); l.setBasic(s.getBasic()); l.setAllowances(s.getAllowances()); l.setGross(s.getGross());
        l.setNssf(s.getNssf()); l.setShif(s.getShif()); l.setAhl(s.getAhl()); l.setTaxablePay(s.getTaxablePay()); l.setTaxCharged(s.getTaxCharged());
        l.setPersonalRelief(s.getPersonalRelief()); l.setPaye(s.getPaye()); l.setNet(s.getNet()); l.setEmployerNssf(s.getEmployerNssf());
        l.setEmployerAhl(s.getEmployerAhl()); l.setBankCode(s.getBankCode()); l.setBankAccount(s.getBankAccount());
        return l;
    }

    /** Deterministic CSV (sorted by employee number). Reference = employeeNo-period for reconciliation against the statement. */
    static String bankFile(PayrollBatch b) {
        var sb = new StringBuilder("bank_code,account,name,amount,reference,line_id\n");
        for (var l : b.getLines()) {
            sb.append(csv(l.getBankCode())).append(',').append(csv(l.getBankAccount())).append(',').append(csv(l.getFullName())).append(',')
                    .append(l.getNet()).append(',').append(csv(l.getEmployeeNo() + "-" + l.getPeriod())).append(',').append(l.getId()).append('\n');
        }
        return sb.toString();
    }

    /** RFC 4180 quoting so a value can never add a column or a record. Quote when it holds a comma, quote, CR or LF. */
    static String csv(String s) {
        String v = nz(s);
        if (v.indexOf(',') < 0 && v.indexOf('"') < 0 && v.indexOf('\r') < 0 && v.indexOf('\n') < 0) return v;
        return '"' + v.replace("\"", "\"\"") + '"';
    }

    private static String nz(String s) { return s == null ? "" : s; }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static void parsePeriod(String p) {
        if (p == null || !p.matches("\\d{4}-(0[1-9]|1[0-2])")) throw ApiException.badRequest("bad-period", "Period must be YYYY-MM");
    }

    private void requireMaker(PayrollBatch b) {
        if (!CurrentUser.require().id().equals(b.getPreparedBy())) throw ApiException.forbidden("not-preparer", "Only the batch preparer can do this");
    }

    private UUID facility() {
        var f = CurrentUser.require().facilityId();
        if (f == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        return f;
    }

    private PayrollBatch owned(PayrollBatch b) {
        if (!b.getFacilityId().equals(facility())) throw ApiException.notFound("Payroll batch", b.getId());
        return b;
    }

    private PayrollBatch load(UUID id) { return owned(batches.findById(id).orElseThrow(() -> ApiException.notFound("Payroll batch", id))); }
}
