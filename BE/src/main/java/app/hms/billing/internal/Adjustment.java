package app.hms.billing.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "adjustment")
@Getter
@Setter
public class Adjustment {
    /** CREDIT_NOTE is fiscalized with KRA; WRITE_OFF is internal accounting only. */
    public enum Type { CREDIT_NOTE, WRITE_OFF }

    @Id private UUID id;
    private UUID invoiceId;
    @Enumerated(EnumType.STRING) private Type type;
    private BigDecimal amount;
    private String reason;
    private String idempotencyKey;
    private UUID createdBy;
    private Instant createdAt = Instant.now();
}
