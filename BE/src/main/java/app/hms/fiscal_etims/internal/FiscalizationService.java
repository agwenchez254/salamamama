package app.hms.fiscal_etims.internal;

import app.hms.audit.AuditService;
import app.hms.fiscal_etims.FiscalStatus;
import app.hms.fiscal_etims.FiscalizationPort;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fiscalization lifecycle. A KRA outage only moves documents to FAILED_RETRYABLE / RECONCILIATION_REQUIRED —
 * triage, delivery charting and emergency care never call or wait on this class.
 */
@Service
public class FiscalizationService {
    private static final Logger log = LoggerFactory.getLogger(FiscalizationService.class);

    private final FiscalDocumentRepository docs;
    private final FiscalExchangeRepository exchanges;
    private final FiscalizationPort port;
    private final AuditService audit;
    private final int maxAttempts;

    FiscalizationService(FiscalDocumentRepository docs, FiscalExchangeRepository exchanges, FiscalizationPort port, AuditService audit,
                         @Value("${hms.billing.etims.max-attempts}") int maxAttempts) {
        this.docs = docs; this.exchanges = exchanges; this.port = port; this.audit = audit; this.maxAttempts = maxAttempts;
    }

    /** One transaction per document (called through the proxy by the worker). Returns true when it reached a terminal state. */
    @Transactional
    public boolean attempt(UUID docId, Instant now) {
        var d = docs.lockById(docId).orElse(null);
        boolean due = d != null && (d.getStatus() == FiscalStatus.PENDING_FISCALIZATION || d.getStatus() == FiscalStatus.FAILED_RETRYABLE)
                && !d.getNextAttemptAt().isAfter(now);
        if (!due) return false;

        var submission = build(d);
        String requestJson = toJson(submission);
        d.setRequestHash(sha256(requestJson));
        exchange(d.getId(), "REQUEST", requestJson, null);
        d.setAttempts(d.getAttempts() + 1);

        FiscalizationPort.Result result;
        try {
            result = port.submit(submission);
        } catch (RuntimeException e) {   // adapters must not throw; if they do, treat as an outage
            result = new FiscalizationPort.Result.Retryable("Adapter error: " + e.getClass().getSimpleName(), "{\"exception\":true}");
        }
        exchange(d.getId(), "RESPONSE", result.rawResponse(), result.getClass().getSimpleName());

        switch (result) {
            case FiscalizationPort.Result.Success ok -> {
                d.setStatus(FiscalStatus.FISCALIZED);
                d.setEtimsInvoiceNo(ok.etimsInvoiceNo());
                d.setReceiptNo(ok.receiptNo());
                d.setControlCode(ok.controlCode());
                d.setVerificationUrl(ok.verificationUrl());
                d.setFiscalizedAt(ok.signedAt());
                d.setLastError(null);
                return true;
            }
            case FiscalizationPort.Result.Retryable r -> {
                d.setLastError(truncate(r.reason()));
                if (d.getAttempts() >= maxAttempts) {
                    deadLetter(d, "Retries exhausted: " + r.reason());
                    return true;
                }
                d.setStatus(FiscalStatus.FAILED_RETRYABLE);
                d.setNextAttemptAt(now.plus(backoff(d.getAttempts())));
                log.warn("eTIMS attempt {} for {} failed (retry scheduled): {}", d.getAttempts(), d.getId(), r.reason());
                return false;
            }
            case FiscalizationPort.Result.Rejected r -> {
                deadLetter(d, "Rejected: " + r.reason());
                return true;
            }
        }
    }

    private void deadLetter(FiscalDocument d, String why) {
        d.setStatus(FiscalStatus.RECONCILIATION_REQUIRED);
        d.setDeadLetteredAt(Instant.now());
        d.setLastError(truncate(why));
        log.error("Fiscal document {} moved to the reconciliation queue: {}", d.getId(), why);
    }

    /** Exponential backoff: 30s, 1m, 2m, 4m … capped at 1h. */
    public static Duration backoff(int attempts) {
        return Duration.ofSeconds(Math.min(3600L, 30L << Math.min(Math.max(attempts - 1, 0), 10)));
    }

    // ---- queue & reconciliation (facility-scoped) ----

    @Transactional(readOnly = true)
    public Page<FiscalDocument> list(Collection<FiscalStatus> statuses, Pageable pageable) {
        var st = statuses == null || statuses.isEmpty() ? EnumSet.allOf(FiscalStatus.class) : statuses;
        return docs.findByFacilityIdAndStatusIn(facility(), st, pageable);
    }

    @Transactional
    public FiscalDocument requeue(UUID id, String reason) {
        var d = owned(id);
        if (d.getStatus() != FiscalStatus.RECONCILIATION_REQUIRED) throw ApiException.conflict("bad-state", "Only documents needing reconciliation can be re-queued");
        requireReason(reason);
        d.setStatus(FiscalStatus.PENDING_FISCALIZATION);
        d.setAttempts(0);
        d.setNextAttemptAt(Instant.now());
        d.setDeadLetteredAt(null);
        audit.event("FISCAL_REQUEUE", "FiscalDocument").resource(id).reason(reason).commit();
        return d;
    }

    /** Record identifiers obtained out-of-band (KRA portal / offline VSCU). Evidence + reason mandatory; audited. */
    @Transactional
    public FiscalDocument markFiscalizedManually(UUID id, String etimsInvoiceNo, String receiptNo, String controlCode, String reason) {
        var d = owned(id);
        if (d.getStatus() != FiscalStatus.RECONCILIATION_REQUIRED) throw ApiException.conflict("bad-state", "Only documents needing reconciliation can be reconciled");
        requireReason(reason);
        if (etimsInvoiceNo == null || etimsInvoiceNo.isBlank() || controlCode == null || controlCode.isBlank()) {
            throw ApiException.unprocessable("evidence-required", "eTIMS invoice number and control code are required");
        }
        d.setStatus(FiscalStatus.FISCALIZED);
        d.setEtimsInvoiceNo(etimsInvoiceNo.trim());
        d.setReceiptNo(receiptNo);
        d.setControlCode(controlCode.trim());
        d.setFiscalizedAt(Instant.now());
        d.setReconciledBy(CurrentUser.require().id());
        d.setReconciledAt(Instant.now());
        audit.event("FISCAL_RECONCILE", "FiscalDocument").resource(id).reason(reason).diff("RECONCILIATION_REQUIRED", "FISCALIZED(manual)").commit();
        return d;
    }

    @Transactional(readOnly = true)
    public List<UUID> dueIds(Instant now, int batch) { return docs.findDueIds(now, PageRequest.of(0, batch)); }

    // ---- helpers ----

    private UUID facility() {
        var f = CurrentUser.require().facilityId();
        if (f == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        return f;
    }

    private FiscalDocument owned(UUID id) {
        var d = docs.findById(id).orElseThrow(() -> ApiException.notFound("Fiscal document", id));
        if (!d.getFacilityId().equals(facility())) throw ApiException.notFound("Fiscal document", id);
        return d;
    }

    private static FiscalizationPort.Submission build(FiscalDocument d) {
        var lines = d.getLines().stream().map(l -> new FiscalizationPort.Line(l.getDescription(), l.getTariffCode(), l.getQuantity(), l.getUnitPrice(),
                l.getTaxClass(), l.getTaxRate(), l.getTaxAmount(), l.getLineTotal())).toList();
        return new FiscalizationPort.Submission(d.getIdempotencyKey(), d.getDocType(), d.getDocumentNumber(), d.getOriginalDocumentNumber(), d.getIssuedAt(),
                d.getCurrency(), lines, d.getTaxTotal(), d.getTotal());
    }

    private void exchange(UUID docId, String direction, String payload, String statusCode) {
        var e = new FiscalExchange();
        e.setId(UUID.randomUUID());
        e.setFiscalDocumentId(docId);
        e.setDirection(direction);
        String p = payload == null ? "" : payload;
        e.setPayload(p);
        e.setPayloadHash(sha256(p));
        e.setStatusCode(statusCode);
        exchanges.save(e);
    }

    /** Deterministic, identity-free JSON for the audit copy of what was sent. */
    private static String toJson(FiscalizationPort.Submission s) {
        var sb = new StringBuilder("{");
        sb.append("\"key\":\"").append(esc(s.idempotencyKey())).append("\",\"type\":\"").append(s.type()).append("\",\"number\":\"").append(esc(s.documentNumber())).append('"');
        if (s.originalDocumentNumber() != null) sb.append(",\"original\":\"").append(esc(s.originalDocumentNumber())).append('"');
        sb.append(",\"currency\":\"").append(s.currency()).append("\",\"total\":").append(s.total()).append(",\"tax\":").append(s.taxTotal()).append(",\"lines\":[");
        for (int i = 0; i < s.lines().size(); i++) {
            var l = s.lines().get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"d\":\"").append(esc(l.description())).append("\",\"q\":").append(l.quantity()).append(",\"p\":").append(l.unitPrice())
                    .append(",\"tc\":\"").append(l.taxClass()).append("\",\"t\":").append(l.taxAmount()).append('}');
        }
        return sb.append("]}").toString();
    }

    private static String esc(String s) { return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\""); }
    private static String truncate(String s) { return s == null ? null : s.length() > 500 ? s.substring(0, 500) : s; }
    private static void requireReason(String r) { if (r == null || r.trim().length() < 5) throw ApiException.unprocessable("reason-required", "A reason is required"); }

    static String sha256(String s) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
