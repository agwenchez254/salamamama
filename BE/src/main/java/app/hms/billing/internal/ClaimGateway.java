package app.hms.billing.internal;

import java.math.BigDecimal;

/**
 * Port to payers (e.g. Kenya SHA, private insurers). Keeps payer-specific rules out of the invoice aggregate.
 * UNVERIFIED: SHA claim payload/endpoint details must be taken from the current payer integration spec.
 */
public interface ClaimGateway {
    record Submission(String idempotencyKey, String payer, String invoiceNumber, String currency, BigDecimal total) {}
    record Receipt(boolean accepted, String externalRef, String message) {}

    Receipt submit(Submission s);
}
