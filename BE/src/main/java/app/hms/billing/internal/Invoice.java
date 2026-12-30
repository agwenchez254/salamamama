package app.hms.billing.internal;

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
@Table(name = "invoice")
@Getter
@Setter
public class Invoice {
    /** DRAFT → ISSUED → PAID ; DRAFT → VOID. Issued invoices are corrected with credit notes, never edited. */
    public enum Status { DRAFT, ISSUED, PAID, VOID }

    @Id private UUID id;
    private String number;
    private UUID patientId;
    private UUID encounterId;
    private UUID facilityId;
    @Enumerated(EnumType.STRING) private Status status = Status.DRAFT;
    private String currency;
    private BigDecimal subtotal = BigDecimal.ZERO;
    private BigDecimal taxTotal = BigDecimal.ZERO;
    private BigDecimal total = BigDecimal.ZERO;
    private String idempotencyKey;
    private Instant issuedAt;
    private Instant createdAt = Instant.now();
    @Version private long version;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "invoice_id", nullable = false)
    @OrderBy("lineNo")
    private List<InvoiceLine> lines = new ArrayList<>();
}
