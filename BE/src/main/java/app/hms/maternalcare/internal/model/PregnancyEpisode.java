package app.hms.maternalcare.internal.model;

import app.hms.maternalcare.internal.domain.RiskFlag;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "pregnancy_episode")
@Getter
@Setter
public class PregnancyEpisode {
    /** State machine: ACTIVE → DELIVERED → CLOSED ; ACTIVE → TERMINATED → CLOSED. */
    public enum Status {
        ACTIVE, DELIVERED, TERMINATED, CLOSED;
        public boolean canMoveTo(Status next) {
            return switch (this) {
                case ACTIVE -> next == DELIVERED || next == TERMINATED;
                case DELIVERED, TERMINATED -> next == CLOSED;
                case CLOSED -> false;
            };
        }
    }
    public enum EddMethod { LMP_NAEGELE, ULTRASOUND }

    @Id private UUID id;
    private UUID patientId;
    private UUID facilityId;
    private LocalDate lmp;
    private LocalDate edd;
    @Enumerated(EnumType.STRING) private EddMethod eddMethod;
    private short gravida;
    private short parity;
    private short abortions;
    @Enumerated(EnumType.STRING) private Status status = Status.ACTIVE;
    private UUID createdBy;
    private Instant createdAt = Instant.now();
    private Instant closedAt;
    @Version private long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "pregnancy_risk_flag", joinColumns = @JoinColumn(name = "episode_id"))
    @Column(name = "flag")
    @Enumerated(EnumType.STRING)
    private Set<RiskFlag> riskFlags = EnumSet.noneOf(RiskFlag.class);

    public void moveTo(Status next) {
        if (!status.canMoveTo(next)) throw app.hms.shared.web.ApiException.conflict("bad-state", "Episode cannot move from " + status + " to " + next);
        status = next;
        if (next == Status.CLOSED) closedAt = Instant.now();
    }
}
