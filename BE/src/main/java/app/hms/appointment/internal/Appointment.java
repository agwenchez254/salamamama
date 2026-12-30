package app.hms.appointment.internal;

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
@Table(name = "appointment")
@Getter
@Setter
public class Appointment {
    public enum Status { BOOKED, CHECKED_IN, COMPLETED, CANCELLED, NO_SHOW;
        public boolean blocksSlot() { return this == BOOKED || this == CHECKED_IN; } }
    public enum Type { ANC, PNC, OPD, FOLLOW_UP }

    @Id private UUID id;
    private UUID patientId;
    private UUID practitionerId;
    private UUID facilityId;
    private Instant startAt;
    private Instant endAt;
    @Enumerated(EnumType.STRING) private Status status = Status.BOOKED;
    @Enumerated(EnumType.STRING) private Type type;
    private String reason;
    private UUID createdBy;
    private Instant createdAt = Instant.now();
    @Version private long version;
}
