package app.hms.fiscal_etims;

import java.time.Instant;
import java.util.UUID;

public record FiscalSummary(UUID id, UUID referenceId, String referenceType, FiscalDocType docType, FiscalStatus status, int attempts,
                            Instant nextAttemptAt, String lastError, String etimsInvoiceNo, String receiptNo, String controlCode,
                            String verificationUrl, Instant fiscalizedAt, Instant deadLetteredAt) {}
