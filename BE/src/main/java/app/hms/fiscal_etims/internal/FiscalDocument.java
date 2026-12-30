package app.hms.fiscal_etims.internal;

import app.hms.fiscal_etims.FiscalDocType;
import app.hms.fiscal_etims.FiscalStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "fiscal_document")
@Getter
@Setter
public class FiscalDocument {
    @Id private UUID id;
    private UUID facilityId;
    private String referenceType;
    private UUID referenceId;
    @Enumerated(EnumType.STRING) private FiscalDocType docType;
    @Enumerated(EnumType.STRING) private FiscalStatus status = FiscalStatus.PENDING_FISCALIZATION;
    private String idempotencyKey;
    private String documentNumber;
    private String originalDocumentNumber;
    private Instant issuedAt;
    private String currency;
    private BigDecimal taxTotal;
    private BigDecimal total;
    private int attempts;
    private Instant nextAttemptAt = Instant.now();
    private String lastError;
    private String etimsInvoiceNo;
    private String receiptNo;
    private String controlCode;
    private String verificationUrl;
    private Instant fiscalizedAt;
    private String requestHash;
    private Instant deadLetteredAt;
    private UUID reconciledBy;
    private Instant reconciledAt;
    private Instant createdAt = Instant.now();
    @Version private long version;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "fiscal_document_id", nullable = false)
    @OrderBy("lineNo")
    private List<FiscalDocumentLine> lines = new ArrayList<>();
}
