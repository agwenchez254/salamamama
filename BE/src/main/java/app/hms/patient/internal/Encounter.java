package app.hms.patient.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "encounter")
@Getter
@Setter
public class Encounter {
    public enum Status { ARRIVED, TRIAGED, IN_PROGRESS, FINISHED, CANCELLED;
        public boolean isActive() { return this == ARRIVED || this == TRIAGED || this == IN_PROGRESS; } }
    public enum EncounterClass { OPD, IPD, EMERGENCY }

    @Id private UUID id;
    private UUID patientId;
    private UUID facilityId;
    @Column(name = "class") @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING) private EncounterClass encounterClass;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING) private Status status = Status.ARRIVED;
    private UUID wardId;
    private UUID bedId;
    private short priority = 3;
    private String chiefComplaint;
    private UUID practitionerId;
    private Instant startedAt = Instant.now();
    private Instant endedAt;
    @Version private long version;
}
