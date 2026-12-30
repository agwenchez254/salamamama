package app.hms.billing.internal;

import app.hms.audit.AuditService;
import app.hms.entitlements.EntitlementService;
import app.hms.entitlements.Feature;
import app.hms.fiscal_etims.FiscalDocType;
import app.hms.fiscal_etims.FiscalQueue;
import app.hms.fiscal_etims.FiscalRequest;
import app.hms.fiscal_etims.FiscalStatus;
import app.hms.fiscal_etims.FiscalSummary;
import app.hms.fiscal_etims.FiscalizationPort;
import app.hms.patient.AccessScope;
import app.hms.patient.EncounterClosed;
import app.hms.patient.PatientAccess;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillingService {
    public record LineCmd(String description, String tariffCode, BigDecimal quantity, BigDecimal unitPrice, String taxClass, BigDecimal taxRate) {}

    private static final Logger log = LoggerFactory.getLogger(BillingService.class);

    private final Repositories.Invoices invoices;
    private final Repositories.Adjustments adjustments;
    private final Repositories.Claims claims;
    private final FiscalQueue fiscal;
    private final EntitlementService entitlements;
    private final ClaimGateway claimGateway;
    private final PatientAccess patients;
    private final AuditService audit;
    private final String currency;

    BillingService(Repositories.Invoices invoices, Repositories.Adjustments adjustments, Repositories.Claims claims, FiscalQueue fiscal,
                   EntitlementService entitlements, ClaimGateway claimGateway, PatientAccess patients, AuditService audit, @Value("${hms.billing.currency}") String currency) {
        this.invoices = invoices; this.adjustments = adjustments; this.claims = claims; this.fiscal = fiscal; this.entitlements = entitlements;
        this.claimGateway = claimGateway; this.patients = patients; this.audit = audit; this.currency = currency;
    }

    /** Idempotent on the key: a retry returns the same invoice; reuse with a different patient is rejected. */
    @Transactional
    public Invoice createDraft(UUID patientId, UUID encounterId, List<LineCmd> lines, String idempotencyKey) {
        var p = patients.requireAccessible(patientId, AccessScope.BILLING);
        var existing = invoices.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!existing.get().getPatientId().equals(patientId)) throw ApiException.conflict("idempotency-mismatch", "Idempotency key was used for a different request");
            return existing.get();
        }
        var inv = newInvoice(patientId, encounterId, p.facilityId(), idempotencyKey);
        applyLines(inv, lines);
        return invoices.save(inv);
    }

    @Transactional
    public Invoice replaceDraftLines(UUID invoiceId, List<LineCmd> lines) {
        var inv = load(invoiceId);
        if (inv.getStatus() != Invoice.Status.DRAFT) throw ApiException.conflict("bad-state", "Only draft invoices can be edited; use a credit note");
        inv.getLines().clear();
        applyLines(inv, lines);
        return inv;
    }

    @Transactional
    public Invoice issue(UUID invoiceId) {
        var inv = load(invoiceId);
        if (inv.getStatus() == Invoice.Status.ISSUED) return inv;   // idempotent
        if (inv.getStatus() != Invoice.Status.DRAFT) throw ApiException.conflict("bad-state", "Invoice is " + inv.getStatus());
        if (inv.getLines().isEmpty()) throw ApiException.unprocessable("no-lines", "Add at least one line before issuing");
        inv.setStatus(Invoice.Status.ISSUED);
        inv.setIssuedAt(Instant.now());
        enqueueFiscal(inv, null);   // local insert only; KRA submission happens asynchronously
        audit.event("ISSUE", "Invoice").resource(inv.getId()).patient(inv.getPatientId()).commit();
        return inv;
    }

    @Transactional
    public Invoice markPaid(UUID invoiceId) {
        var inv = load(invoiceId);
        if (inv.getStatus() == Invoice.Status.PAID) return inv;
        if (inv.getStatus() != Invoice.Status.ISSUED) throw ApiException.conflict("bad-state", "Only issued invoices can be paid");
        inv.setStatus(Invoice.Status.PAID);
        return inv;
    }

    @Transactional
    public Invoice voidDraft(UUID invoiceId, String reason) {
        var inv = load(invoiceId);
        if (inv.getStatus() != Invoice.Status.DRAFT) throw ApiException.conflict("bad-state", "Issued invoices are reversed with a credit note");
        inv.setStatus(Invoice.Status.VOID);
        audit.event("VOID", "Invoice").resource(inv.getId()).patient(inv.getPatientId()).reason(reason).commit();
        return inv;
    }

    /** Idempotent credit note / write-off. Credit notes are enqueued for eTIMS fiscalization. */
    @Transactional
    public Adjustment adjust(UUID invoiceId, Adjustment.Type type, BigDecimal amount, String reason, String idempotencyKey) {
        var inv = load(invoiceId);
        var existing = adjustments.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            var a = existing.get();
            if (!a.getInvoiceId().equals(invoiceId) || a.getAmount().compareTo(amount) != 0) throw ApiException.conflict("idempotency-mismatch", "Idempotency key was used for a different request");
            return a;
        }
        if (inv.getStatus() != Invoice.Status.ISSUED && inv.getStatus() != Invoice.Status.PAID) throw ApiException.conflict("bad-state", "Only issued or paid invoices can be adjusted");
        if (reason == null || reason.trim().length() < 5) throw ApiException.unprocessable("reason-required", "A reason is required");
        if (amount.signum() <= 0) throw ApiException.unprocessable("amount", "Amount must be positive");
        BigDecimal remaining = inv.getTotal().subtract(adjustments.totalFor(invoiceId));
        if (amount.compareTo(remaining) > 0) throw ApiException.unprocessable("amount", "Adjustment exceeds the remaining invoice balance (" + remaining + ")");
        var a = new Adjustment();
        a.setId(UUID.randomUUID());
        a.setInvoiceId(invoiceId);
        a.setType(type);
        a.setAmount(amount);
        a.setReason(reason.trim());
        a.setIdempotencyKey(idempotencyKey);
        a.setCreatedBy(CurrentUser.require().id());
        adjustments.save(a);
        if (type == Adjustment.Type.CREDIT_NOTE) enqueueFiscal(inv, a);
        audit.event("ADJUST", "Invoice").resource(invoiceId).patient(inv.getPatientId()).reason(reason).diff(null, type + " " + amount).commit();
        return a;
    }

    @Transactional(readOnly = true)
    public Invoice get(UUID id) { return load(id); }

    @Transactional(readOnly = true)
    public List<Invoice> forPatient(UUID patientId) {
        patients.requireAccessible(patientId, AccessScope.BILLING);
        return invoices.findByPatientIdOrderByCreatedAtDesc(patientId);
    }

    // ---- claims ----

    /** Sharing with a payer needs the patient's explicit BILLING_PAYER consent (DPA 2019). */
    @Transactional
    public Claim submitClaim(UUID invoiceId, String payer, String idempotencyKey) {
        entitlements.require(Feature.ETIMS_SHA_CONNECTOR);
        var inv = load(invoiceId);
        var existing = claims.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            // A key is only a replay when it names the same invoice and payer; otherwise it must not reveal another claim.
            var e = existing.get();
            if (!e.getInvoiceId().equals(invoiceId) || !e.getPayer().equals(payer)) {
                throw ApiException.conflict("idempotency-mismatch", "This Idempotency-Key was already used for a different request");
            }
            return e;
        }
        if (inv.getStatus() != Invoice.Status.ISSUED) throw ApiException.conflict("bad-state", "Only issued invoices can be claimed");
        if (!patients.hasActiveConsent(inv.getPatientId(), "BILLING_PAYER")) {
            throw ApiException.forbidden("consent-required", "No active consent to share billing data with payers");
        }
        var c = new Claim();
        c.setId(UUID.randomUUID());
        c.setInvoiceId(invoiceId);
        c.setPayer(payer);
        c.setIdempotencyKey(idempotencyKey);
        claims.save(c);
        c.moveTo(Claim.Status.SUBMITTED);
        c.setSubmittedAt(Instant.now());
        var receipt = claimGateway.submit(new ClaimGateway.Submission(idempotencyKey, payer, inv.getNumber(), inv.getCurrency(), inv.getTotal()));
        c.setExternalRef(receipt.externalRef());
        audit.event("CLAIM_SUBMIT", "Claim").resource(c.getId()).patient(inv.getPatientId()).reason("payer=" + payer).commit();
        return c;
    }

    @Transactional
    public Claim applyClaimResponse(UUID claimId, Claim.Status status, String rejectionReason) {
        var c = claims.findById(claimId).orElseThrow(() -> ApiException.notFound("Claim", claimId));
        var inv = load(c.getInvoiceId()); // facility and patient-access check: 404/403 for another facility's claim
        c.moveTo(status);
        c.setRespondedAt(Instant.now());
        if (status == Claim.Status.REJECTED) c.setRejectionReason(rejectionReason);
        audit.event("CLAIM_RESPONSE", "Claim").resource(c.getId()).patient(inv.getPatientId()).reason("status=" + status).commit();
        return c;
    }

    @Transactional(readOnly = true)
    public List<Claim> claimsFor(UUID invoiceId) { load(invoiceId); return claims.findByInvoiceId(invoiceId); }

    // ---- event-driven draft ----

    /** Opens an empty draft when an encounter closes; clinicians never wait on this and a failure is retried from the outbox. */
    @ApplicationModuleListener
    void on(EncounterClosed e) {
        String key = "enc-" + e.encounterId();
        if (invoices.findByIdempotencyKey(key).isPresent()) return;
        var inv = newInvoice(e.patientId(), e.encounterId(), e.facilityId(), key);
        invoices.save(inv);
        log.info("Draft invoice {} opened for closed encounter {}", inv.getNumber(), e.encounterId());
    }

    // ---- internals ----

    private Invoice newInvoice(UUID patientId, UUID encounterId, UUID facilityId, String key) {
        var inv = new Invoice();
        inv.setId(UUID.randomUUID());
        inv.setNumber(invoices.nextNumber());
        inv.setPatientId(patientId);
        inv.setEncounterId(encounterId);
        inv.setFacilityId(facilityId);
        inv.setCurrency(currency);
        inv.setIdempotencyKey(key);
        return inv;
    }

    private Invoice load(UUID id) {
        var inv = invoices.findById(id).orElseThrow(() -> ApiException.notFound("Invoice", id));
        patients.requireAccessible(inv.getPatientId(), AccessScope.BILLING);
        return inv;
    }

    private void applyLines(Invoice inv, List<LineCmd> cmds) {
        BigDecimal subtotal = BigDecimal.ZERO, tax = BigDecimal.ZERO;
        short n = 1;
        for (var c : cmds) {
            if (c.quantity().signum() <= 0 || c.unitPrice().signum() < 0) throw ApiException.unprocessable("line", "Quantity must be positive and price non-negative");
            BigDecimal net = c.quantity().multiply(c.unitPrice()).setScale(2, RoundingMode.HALF_UP);
            // Tax class → rate mapping is request-supplied until the eTIMS tax classes and health-service exemptions are confirmed (TODO verify with KRA).
            BigDecimal rate = c.taxRate() == null ? BigDecimal.ZERO : c.taxRate();
            BigDecimal lineTax = net.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            var l = new InvoiceLine();
            l.setId(UUID.randomUUID());
            l.setLineNo(n++);
            l.setDescription(c.description());
            l.setTariffCode(c.tariffCode());
            l.setQuantity(c.quantity());
            l.setUnitPrice(c.unitPrice());
            l.setTaxClass(c.taxClass() == null ? "A" : c.taxClass());
            l.setTaxRate(rate);
            l.setTaxAmount(lineTax);
            l.setLineTotal(net.add(lineTax));
            inv.getLines().add(l);
            subtotal = subtotal.add(net);
            tax = tax.add(lineTax);
        }
        inv.setSubtotal(subtotal);
        inv.setTaxTotal(tax);
        inv.setTotal(subtotal.add(tax));
    }

    /** Hands a self-contained snapshot to fiscal_etims when the facility holds the eTIMS connector; otherwise fiscalization is not applicable. */
    private void enqueueFiscal(Invoice inv, Adjustment credit) {
        if (!entitlements.isEnabled(inv.getFacilityId(), Feature.ETIMS_SHA_CONNECTOR)) return;
        if (credit == null) {
            var lines = inv.getLines().stream().map(l -> new FiscalizationPort.Line(l.getDescription(), l.getTariffCode(), l.getQuantity(), l.getUnitPrice(),
                    l.getTaxClass(), l.getTaxRate(), l.getTaxAmount(), l.getLineTotal())).toList();
            fiscal.enqueue(new FiscalRequest("fisc-inv-" + inv.getId(), inv.getFacilityId(), "INVOICE", inv.getId(), FiscalDocType.INVOICE, inv.getNumber(), null,
                    inv.getIssuedAt(), inv.getCurrency(), lines, inv.getTaxTotal(), inv.getTotal()));
        } else {
            // TODO: pro-rata tax lines once eTIMS tax classes / exemptions are confirmed (spec unverified).
            var line = new FiscalizationPort.Line("Credit note: " + credit.getReason(), null, BigDecimal.ONE, credit.getAmount(), "A", BigDecimal.ZERO,
                    BigDecimal.ZERO, credit.getAmount());
            fiscal.enqueue(new FiscalRequest("fisc-cn-" + credit.getId(), inv.getFacilityId(), "ADJUSTMENT", credit.getId(), FiscalDocType.CREDIT_NOTE,
                    inv.getNumber() + "-CN", inv.getNumber(), credit.getCreatedAt(), inv.getCurrency(), List.of(line), BigDecimal.ZERO, credit.getAmount()));
        }
    }

    /** Fiscal documents of an invoice, including its credit notes. */
    @Transactional(readOnly = true)
    public List<FiscalSummary> fiscalSummaries(UUID invoiceId) {
        var out = new java.util.ArrayList<>(fiscal.summariesFor(invoiceId));
        adjustments.findByInvoiceIdOrderByCreatedAt(invoiceId).forEach(a -> out.addAll(fiscal.summariesFor(a.getId())));
        return out;
    }

    /** Worst fiscal state across the invoice and its credit notes; NOT_REQUIRED for drafts or facilities without the connector. */
    @Transactional(readOnly = true)
    public String fiscalStatus(Invoice inv) {
        if (inv.getStatus() == Invoice.Status.DRAFT || inv.getStatus() == Invoice.Status.VOID) return "NOT_REQUIRED";
        return fiscalSummaries(inv.getId()).stream().map(FiscalSummary::status).max(java.util.Comparator.comparingInt(FiscalStatus::urgency))
                .map(Enum::name).orElse("NOT_REQUIRED");
    }
}
