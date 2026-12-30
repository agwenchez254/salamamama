package app.hms.fiscal_etims;

/**
 * PENDING_FISCALIZATION (queued, not attempted) → FISCALIZED | FAILED_RETRYABLE (attempted, retry scheduled) → …
 * FAILED_RETRYABLE → FISCALIZED | RECONCILIATION_REQUIRED (rejected or retries exhausted).
 * RECONCILIATION_REQUIRED → PENDING_FISCALIZATION (requeue) | FISCALIZED (manual, with evidence).
 */
public enum FiscalStatus {
    PENDING_FISCALIZATION, FISCALIZED, FAILED_RETRYABLE, RECONCILIATION_REQUIRED;

    /** Precedence when summarising several documents of one invoice: the worst state wins. */
    public int urgency() {
        return switch (this) { case RECONCILIATION_REQUIRED -> 3; case FAILED_RETRYABLE -> 2; case PENDING_FISCALIZATION -> 1; case FISCALIZED -> 0; };
    }
}
