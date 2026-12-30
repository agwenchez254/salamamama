package app.hms.maternalcare.internal.model;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "referral")
@Getter
@Setter
public class Referral {
    public enum Type { MENTAL_HEALTH, OBSTETRIC_EMERGENCY, NICU, LACTATION }
    public enum Status { REQUESTED, SCHEDULED, ATTENDED, DECLINED, CANCELLED }

    @Id private UUID id;
    private UUID patientId;
    private UUID episodeId;
    private UUID escalationId;
    @Enumerated(EnumType.STRING) private Type type;
    @Enumerated(EnumType.STRING) private Status status = Status.REQUESTED;
    private String destination;
    private Instant requestedAt = Instant.now();
    private Instant scheduledFor;
    private Instant attendedAt;
    private String notes;
    private UUID requestedBy;
}
