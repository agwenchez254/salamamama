package app.hms.maternalcare.internal.model;

import app.hms.shared.coding.CodeableConcept;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "immunization")
@Getter
@Setter
public class ImmunizationRecord {
    public enum Status { DUE, COMPLETED, MISSED, NOT_DONE }

    @Id private UUID id;
    private UUID patientId;
    @Embedded private CodeableConcept vaccine;
    private short doseNumber;
    private LocalDate dueDate;
    @Enumerated(EnumType.STRING) private Status status = Status.DUE;
    private Instant administeredAt;
    private String lotNumber;
    private UUID administeredBy;
    private String origin;
}
