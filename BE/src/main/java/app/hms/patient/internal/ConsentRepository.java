package app.hms.patient.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsentRepository extends JpaRepository<PatientConsent, UUID> {
    List<PatientConsent> findByPatientIdOrderByGrantedAtDesc(UUID patientId);
    Optional<PatientConsent> findFirstByPatientIdAndPurposeOrderByGrantedAtDesc(UUID patientId, String purpose);
}
