package app.hms.maternalcare.internal.model;

import app.hms.shared.coding.CodeableConcept;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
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

/**
 * FHIR Observation. Immutable clinical content: the only permitted mutation is status FINAL → AMENDED/ENTERED_IN_ERROR
 * when a newer row supersedes it (addendum semantics, no silent overwrite).
 */
@Entity
@Table(name = "clinical_observation")
@Getter
@Setter
public class ClinicalObservation {
    public enum Status { FINAL, AMENDED, ENTERED_IN_ERROR }
    public enum Source { MANUAL, DEVICE, LAB_INTERFACE }

    @Id private UUID id;
    private UUID patientId;
    private UUID episodeId;
    private UUID encounterId;
    private String category;
    @Embedded private CodeableConcept code;
    private BigDecimal valueNumeric;
    private String valueUnit;
    private String valueText;
    private Instant effectiveAt;
    private Instant issuedAt = Instant.now();
    private boolean lateArrival;
    @Enumerated(EnumType.STRING) private Status status = Status.FINAL;
    private UUID supersedesId;
    private String correctionReason;
    @Enumerated(EnumType.STRING) @Column(name = "source") private Source source = Source.MANUAL;
    private String sourceDetail;
    private UUID recordedBy;
}
