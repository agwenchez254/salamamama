package app.hms.billing.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.audit.Audited;
import app.hms.fiscal_etims.FiscalSummary;
import app.hms.billing.internal.Adjustment;
import app.hms.billing.internal.BillingService;
import app.hms.billing.internal.Claim;
import app.hms.billing.internal.Invoice;
import app.hms.shared.security.PatientScoped;
import app.hms.shared.web.ApiException;
import app.hms.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Billing API. State-changing calls accept an Idempotency-Key so client/network retries never double-charge or double-fiscalize. */
@RestController
@RequiresFeature(Feature.CORE_HMS)
@RequestMapping("/api/v1/billing")
class BillingController {
    record LineRequest(@NotBlank @Size(max = 300) String description, @Size(max = 40) String tariffCode, @NotNull @DecimalMin("0.01") BigDecimal quantity,
                       @NotNull @DecimalMin("0.00") BigDecimal unitPrice, @Size(max = 2) String taxClass, @DecimalMin("0.00") BigDecimal taxRate) {
        BillingService.LineCmd cmd() { return new BillingService.LineCmd(description, tariffCode, quantity, unitPrice, taxClass, taxRate); }
    }
    record DraftRequest(@NotNull UUID patientId, UUID encounterId, @Valid List<LineRequest> lines) implements PatientScoped {}
    record LinesRequest(@NotEmpty @Valid List<LineRequest> lines) {}
    record VoidRequest(@NotBlank @Size(min = 5, max = 500) String reason) {}
    record AdjustRequest(@NotNull Adjustment.Type type, @NotNull @DecimalMin("0.01") BigDecimal amount, @NotBlank @Size(min = 5, max = 500) String reason) {}
    record ClaimRequest(@NotBlank @Size(max = 30) String payer) {}
    record ClaimStatusRequest(@NotNull Claim.Status status, @Size(max = 500) String rejectionReason) {}
    record LineView(short lineNo, String description, String tariffCode, BigDecimal quantity, BigDecimal unitPrice, String taxClass, BigDecimal taxRate,
                    BigDecimal taxAmount, BigDecimal lineTotal) {}
    record InvoiceView(UUID id, String number, UUID patientId, UUID encounterId, String status, String currency, BigDecimal subtotal, BigDecimal taxTotal,
                       BigDecimal total, Instant issuedAt, String fiscalStatus, List<LineView> lines, List<FiscalSummary> fiscalDocuments, long version) implements PatientScoped {}
    record AdjustmentView(UUID id, UUID invoiceId, String type, BigDecimal amount, String reason, Instant createdAt) {
        static AdjustmentView of(Adjustment a) { return new AdjustmentView(a.getId(), a.getInvoiceId(), a.getType().name(), a.getAmount(), a.getReason(), a.getCreatedAt()); }
    }
    record ClaimView(UUID id, UUID invoiceId, String payer, String status, String externalRef, Instant submittedAt, Instant respondedAt, String rejectionReason) {
        static ClaimView of(Claim c) { return new ClaimView(c.getId(), c.getInvoiceId(), c.getPayer(), c.getStatus().name(), c.getExternalRef(), c.getSubmittedAt(), c.getRespondedAt(), c.getRejectionReason()); }
    }

    private final BillingService billing;

    BillingController(BillingService billing) { this.billing = billing; }

    private InvoiceView view(Invoice i) {
        return new InvoiceView(i.getId(), i.getNumber(), i.getPatientId(), i.getEncounterId(), i.getStatus().name(), i.getCurrency(), i.getSubtotal(), i.getTaxTotal(),
                i.getTotal(), i.getIssuedAt(), billing.fiscalStatus(i),
                i.getLines().stream().map(l -> new LineView(l.getLineNo(), l.getDescription(), l.getTariffCode(), l.getQuantity(), l.getUnitPrice(), l.getTaxClass(),
                        l.getTaxRate(), l.getTaxAmount(), l.getLineTotal())).toList(),
                billing.fiscalSummaries(i.getId()), i.getVersion());
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank() || key.length() > 70) throw ApiException.badRequest("idempotency-key", "Idempotency-Key must be 1-70 characters");
    }

    @PostMapping("/invoices")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('BILLING')")
    @Audited(action = "CREATE", resource = "Invoice")
    InvoiceView draft(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody DraftRequest r) {
        requireKey(key);
        return view(billing.createDraft(r.patientId(), r.encounterId(), r.lines() == null ? List.of() : r.lines().stream().map(LineRequest::cmd).toList(), "inv-" + key));
    }

    @PutMapping("/invoices/{id}/lines")
    @PreAuthorize("hasRole('BILLING')")
    @Audited(action = "UPDATE", resource = "Invoice")
    InvoiceView lines(@PathVariable UUID id, @Valid @RequestBody LinesRequest r) { return view(billing.replaceDraftLines(id, r.lines().stream().map(LineRequest::cmd).toList())); }

    @PostMapping("/invoices/{id}/issue")
    @PreAuthorize("hasRole('BILLING')")
    InvoiceView issue(@PathVariable UUID id) { return view(billing.issue(id)); }

    @PostMapping("/invoices/{id}/pay")
    @PreAuthorize("hasRole('BILLING')")
    @Audited(action = "UPDATE", resource = "Invoice")
    InvoiceView pay(@PathVariable UUID id) { return view(billing.markPaid(id)); }

    @PostMapping("/invoices/{id}/void")
    @PreAuthorize("hasRole('BILLING')")
    InvoiceView voidDraft(@PathVariable UUID id, @Valid @RequestBody VoidRequest r) { return view(billing.voidDraft(id, r.reason())); }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAnyRole('BILLING','OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "READ", resource = "Invoice")
    InvoiceView get(@PathVariable UUID id) { return view(billing.get(id)); }

    @GetMapping("/patients/{patientId}/invoices")
    @PreAuthorize("hasAnyRole('BILLING','OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "READ", resource = "Invoice")
    List<InvoiceView> forPatient(@PathVariable UUID patientId) { return billing.forPatient(patientId).stream().map(this::view).toList(); }

    @PostMapping("/invoices/{id}/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('BILLING')")
    AdjustmentView adjust(@PathVariable UUID id, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody AdjustRequest r) {
        requireKey(key);
        return AdjustmentView.of(billing.adjust(id, r.type(), r.amount(), r.reason(), "adj-" + key));
    }

    @PostMapping("/invoices/{id}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('BILLING')")
    ClaimView claim(@PathVariable UUID id, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody ClaimRequest r) {
        requireKey(key);
        return ClaimView.of(billing.submitClaim(id, r.payer(), "clm-" + key));
    }

    @PostMapping("/claims/{id}/status")
    @PreAuthorize("hasRole('BILLING')")
    ClaimView claimStatus(@PathVariable UUID id, @Valid @RequestBody ClaimStatusRequest r) { return ClaimView.of(billing.applyClaimResponse(id, r.status(), r.rejectionReason())); }

    @GetMapping("/invoices/{id}/claims")
    @PreAuthorize("hasRole('BILLING')")
    List<ClaimView> claims(@PathVariable UUID id) { return billing.claimsFor(id).stream().map(ClaimView::of).toList(); }
}
