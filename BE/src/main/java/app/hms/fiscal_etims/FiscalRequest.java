package app.hms.fiscal_etims;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Self-contained snapshot handed over by the billing module; identity-free by design (data minimisation). */
public record FiscalRequest(String idempotencyKey, UUID facilityId, String referenceType, UUID referenceId, FiscalDocType docType,
                            String documentNumber, String originalDocumentNumber, Instant issuedAt, String currency,
                            List<FiscalizationPort.Line> lines, BigDecimal taxTotal, BigDecimal total) {}
