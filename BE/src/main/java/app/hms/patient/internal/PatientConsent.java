package app.hms.patient.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "patient_consent")
@Getter
@Setter
public class PatientConsent {
    @Id private UUID id;
    private UUID patientId;
    private String purpose;
    private String lawfulBasis;
    private String recipient;
    private boolean granted;
    private Instant grantedAt = Instant.now();
    private Instant withdrawnAt;
    private UUID recordedBy;
}
