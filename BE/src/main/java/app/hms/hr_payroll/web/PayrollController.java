package app.hms.hr_payroll.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.hr_payroll.internal.PayrollBatch;
import app.hms.hr_payroll.internal.PayrollLine;
import app.hms.hr_payroll.internal.PayrollService;
import app.hms.hr_payroll.internal.RuleSet;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Payroll console API. Role separation: PAYROLL_PREPARER makes, FINANCE_APPROVER checks; nobody approves their own batch. */
@RestController
@RequiresFeature(Feature.HRMS_PAYROLL_ADDON)
@RequestMapping("/api/v1/payroll")
class PayrollController {
    record LineView(UUID id, String employeeNo, String fullName, String period, BigDecimal gross, BigDecimal paye, BigDecimal nssf, BigDecimal shif,
                    BigDecimal ahl, BigDecimal net, PayrollLine.BankStatus bankStatus, String failureReason, String bankRef, boolean payslipReleased,
                    UUID retriedInBatch, boolean hasBankAccount) {
        static LineView of(PayrollLine l) {
            return new LineView(l.getId(), l.getEmployeeNo(), l.getFullName(), l.getPeriod(), l.getGross(), l.getPaye(), l.getNssf(), l.getShif(), l.getAhl(), l.getNet(),
                    l.getBankStatus(), l.getFailureReason(), l.getBankRef(), l.isPayslipReleased(), l.getRetriedInBatch(),
                    l.getBankAccount() != null && !l.getBankAccount().isBlank());
        }
    }
    record BatchView(UUID id, String period, PayrollBatch.Status status, UUID parentBatchId, UUID preparedBy, UUID approvedBy, BigDecimal totalGross,
                     BigDecimal totalNet, String bankFileSha256, Instant lockedAt, Instant approvedAt, Instant sentAt, String rejectedReason, List<LineView> lines) {
        static BatchView of(PayrollBatch b, boolean withLines) {
            return new BatchView(b.getId(), b.getPeriod(), b.getStatus(), b.getParentBatchId(), b.getPreparedBy(), b.getApprovedBy(), b.getTotalGross(), b.getTotalNet(),
                    b.getBankFileSha256(), b.getLockedAt(), b.getApprovedAt(), b.getSentAt(), b.getRejectedReason(),
                    withLines ? b.getLines().stream().map(LineView::of).toList() : List.of());
        }
    }
    record CreateRequest(@NotBlank @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String period) {}
    record ReasonRequest(@NotBlank String reason) {}
    record AttestRequest(@NotBlank String evidence) {}
    record StatementRow(@NotBlank String bankRef, @NotNull UUID lineId, @NotBlank @Pattern(regexp = "SETTLED|FAILED") String status, String reason) {}
    record StatementRequest(@NotEmpty @Valid List<StatementRow> rows) {}
    record BankFixRequest(@NotBlank String bankCode, @NotBlank String account) {}
    record ReleaseRequest(String overrideReason) {}

    private final PayrollService payroll;

    PayrollController(PayrollService payroll) { this.payroll = payroll; }

    @GetMapping("/rule-sets")
    @PreAuthorize("hasAnyRole('PAYROLL_PREPARER','FINANCE_APPROVER','AUDITOR')")
    List<RuleSet> ruleSets() { return payroll.ruleSets(); }

    @PostMapping("/rule-sets/{id}/attest")
    @PreAuthorize("hasRole('FINANCE_APPROVER')")
    RuleSet attest(@PathVariable UUID id, @RequestBody @Valid AttestRequest r) { return payroll.attest(id, r.evidence()); }

    @GetMapping("/batches")
    @PreAuthorize("hasAnyRole('PAYROLL_PREPARER','FINANCE_APPROVER','AUDITOR')")
    List<BatchView> list() { return payroll.list().stream().map(b -> BatchView.of(b, false)).toList(); }

    @GetMapping("/batches/{id}")
    @PreAuthorize("hasAnyRole('PAYROLL_PREPARER','FINANCE_APPROVER','AUDITOR')")
    BatchView get(@PathVariable UUID id) { return BatchView.of(payroll.get(id), true); }

    @PostMapping("/batches")
    @PreAuthorize("hasRole('PAYROLL_PREPARER')")
    BatchView create(@RequestHeader("Idempotency-Key") String key, @RequestBody @Valid CreateRequest r) { return BatchView.of(payroll.create(r.period(), key), true); }

    @PostMapping("/batches/{id}/lock")
    @PreAuthorize("hasRole('PAYROLL_PREPARER')")
    BatchView lock(@PathVariable UUID id) { return BatchView.of(payroll.lock(id), true); }

    @PostMapping("/batches/{id}/submit")
    @PreAuthorize("hasRole('PAYROLL_PREPARER')")
    BatchView submit(@PathVariable UUID id) { return BatchView.of(payroll.submit(id), false); }

    @PostMapping("/batches/{id}/approve")
    @PreAuthorize("hasRole('FINANCE_APPROVER')")
    BatchView approve(@PathVariable UUID id) { return BatchView.of(payroll.approve(id), false); }

    @PostMapping("/batches/{id}/reject")
    @PreAuthorize("hasRole('FINANCE_APPROVER')")
    BatchView reject(@PathVariable UUID id, @RequestBody @Valid ReasonRequest r) { return BatchView.of(payroll.reject(id, r.reason()), false); }

    @PostMapping("/batches/{id}/send")
    @PreAuthorize("hasAnyRole('PAYROLL_PREPARER','FINANCE_APPROVER')")
    BatchView send(@PathVariable UUID id) { return BatchView.of(payroll.sendToBank(id), false); }

    @GetMapping("/batches/{id}/bank-file")
    @PreAuthorize("hasAnyRole('PAYROLL_PREPARER','FINANCE_APPROVER')")
    ResponseEntity<byte[]> bankFile(@PathVariable UUID id) {
        var b = payroll.get(id);
        if (b.getBankFile() == null) throw app.hms.shared.web.ApiException.conflict("not-locked", "Lock the batch to generate the bank file");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("payroll-" + b.getPeriod() + ".csv").build().toString())
                .header("X-Content-SHA256", b.getBankFileSha256())
                .contentType(MediaType.parseMediaType("text/csv")).body(b.getBankFile().getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/batches/{id}/bank-statement")
    @PreAuthorize("hasAnyRole('PAYROLL_PREPARER','FINANCE_APPROVER')")
    BatchView ingest(@PathVariable UUID id, @RequestBody @Valid StatementRequest r) {
        return BatchView.of(payroll.ingestBankStatement(id, r.rows().stream().map(x -> new PayrollService.BankStatement(x.bankRef(), x.lineId(), x.status(), x.reason())).toList()), true);
    }

    @PostMapping("/batches/{id}/retry")
    @PreAuthorize("hasRole('PAYROLL_PREPARER')")
    BatchView retry(@PathVariable UUID id, @RequestHeader("Idempotency-Key") String key) { return BatchView.of(payroll.createRetryBatch(id, key), true); }

    @PostMapping("/lines/{id}/bank-details")
    @PreAuthorize("hasRole('PAYROLL_PREPARER')")
    LineView fix(@PathVariable UUID id, @RequestBody @Valid BankFixRequest r) { return LineView.of(payroll.fixBankDetails(id, r.bankCode(), r.account())); }

    @PostMapping("/lines/{id}/release-payslip")
    @PreAuthorize("hasAnyRole('HR_MANAGER','PAYROLL_PREPARER','FINANCE_APPROVER')")
    LineView release(@PathVariable UUID id, @RequestBody(required = false) ReleaseRequest r) { return LineView.of(payroll.releasePayslip(id, r == null ? null : r.overrideReason())); }

    @GetMapping("/my/payslips")
    @PreAuthorize("hasRole('EMPLOYEE')")
    List<LineView> mine() { return payroll.myPayslips().stream().map(LineView::of).toList(); }
}
