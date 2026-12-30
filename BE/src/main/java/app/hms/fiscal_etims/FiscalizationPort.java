package app.hms.fiscal_etims;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Outbound port to KRA eTIMS. Adapters (OSCU, VSCU, or a certified intermediary) implement this; nothing else knows KRA wire details.
 *
 * <p>UNVERIFIED — must be confirmed against the current KRA eTIMS specification before a production adapter is written:
 * OSCU/VSCU message formats, endpoints and authentication, tax-class codes and rates, credit/debit-note rules,
 * item/stock registration, and the filing/exemption treatment of medical services.
 * TODO: item/stock sync operations (e.g., item registration, stock movements) belong on this port once the spec is confirmed.
 *
 * <p>Contract: idempotent on {@link Submission#idempotencyKey()} (a resubmission returns the original fiscal identifiers);
 * never receives patient identity — only what the fiscal document legally needs; must not throw (return {@link Result.Retryable}).
 */
public interface FiscalizationPort {

    record Line(String description, String tariffCode, BigDecimal quantity, BigDecimal unitPrice, String taxClass, BigDecimal taxRate,
                BigDecimal taxAmount, BigDecimal lineTotal) {}

    record Submission(String idempotencyKey, FiscalDocType type, String documentNumber, String originalDocumentNumber, Instant issuedAt,
                      String currency, List<Line> lines, BigDecimal taxTotal, BigDecimal total) {}

    sealed interface Result permits Result.Success, Result.Retryable, Result.Rejected {
        String rawResponse();
        /** Accepted by KRA: fiscal identifiers / control-unit metadata to store and print. */
        record Success(String etimsInvoiceNo, String receiptNo, String controlCode, String verificationUrl, Instant signedAt, String rawResponse) implements Result {}
        /** Outage/timeout/5xx: safe to retry. */
        record Retryable(String reason, String rawResponse) implements Result {}
        /** Business rejection: retrying cannot help; needs human reconciliation. */
        record Rejected(String reason, String rawResponse) implements Result {}
    }

    Result submit(Submission submission);
}
