package app.hms.billing.internal;

import app.hms.shared.web.ApiException;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "claim")
@Getter
@Setter
public class Claim {
    /** DRAFT → SUBMITTED → ACCEPTED | REJECTED ; ACCEPTED → PAID ; REJECTED → SUBMITTED (resubmission). */
    public enum Status {
        DRAFT, SUBMITTED, ACCEPTED, REJECTED, PAID;
        public boolean canMoveTo(Status n) {
            return switch (this) {
                case DRAFT -> n == SUBMITTED;
                case SUBMITTED -> n == ACCEPTED || n == REJECTED;
                case ACCEPTED -> n == PAID;
                case REJECTED -> n == SUBMITTED;
                case PAID -> false;
            };
        }
    }

    @Id private UUID id;
    private UUID invoiceId;
    private String payer;
    @Enumerated(EnumType.STRING) private Status status = Status.DRAFT;
    private String externalRef;
    private Instant submittedAt;
    private Instant respondedAt;
    private String rejectionReason;
    private String idempotencyKey;
    @Version private long version;

    public void moveTo(Status next) {
        if (!status.canMoveTo(next)) throw ApiException.conflict("bad-state", "Claim cannot move from " + status + " to " + next);
        status = next;
    }
}
