package app.hms.maternalcare.internal.model;

import app.hms.maternalcare.internal.domain.Severity;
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
@Table(name = "escalation")
@Getter
@Setter
public class Escalation {
    /** OPEN → ACKNOWLEDGED → IN_PROGRESS → RESOLVED (OPEN/ACKNOWLEDGED may resolve directly). */
    public enum Status {
        OPEN, ACKNOWLEDGED, IN_PROGRESS, RESOLVED;
        public boolean canMoveTo(Status n) {
            return switch (this) {
                case OPEN -> n == ACKNOWLEDGED || n == RESOLVED;
                case ACKNOWLEDGED -> n == IN_PROGRESS || n == RESOLVED;
                case IN_PROGRESS -> n == RESOLVED;
                case RESOLVED -> false;
            };
        }
    }
    public enum SourceType { OBSERVATION, EPDS, SYMPTOM, OVERDUE_VISIT, POSTPARTUM_VISIT }

    @Id private UUID id;
    private UUID patientId;
    private UUID episodeId;
    private UUID facilityId;
    @Enumerated(EnumType.STRING) private SourceType sourceType;
    private UUID sourceId;
    @Enumerated(EnumType.STRING) private Severity severity;
    private short severityRank;
    private String reason;
    @Enumerated(EnumType.STRING) private Status status = Status.OPEN;
    private UUID assignedTo;
    private String idempotencyKey;
    private UUID raisedBy;
    private Instant raisedAt = Instant.now();
    private Instant acknowledgedAt;
    private Instant resolvedAt;
    private String resolutionNote;
    @Version private long version;

    public void setSeverity(Severity s) { this.severity = s; this.severityRank = (short) (2 - s.ordinal()); }

    public void moveTo(Status next) {
        if (!status.canMoveTo(next)) throw ApiException.conflict("bad-state", "Escalation cannot move from " + status + " to " + next);
        status = next;
        Instant now = Instant.now();
        if (next == Status.ACKNOWLEDGED) acknowledgedAt = now;
        if (next == Status.RESOLVED) resolvedAt = now;
    }
}
