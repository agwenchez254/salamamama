package app.hms.auth.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BreakGlassRepository extends JpaRepository<BreakGlassGrant, UUID> {
    boolean existsByUserIdAndPatientIdAndRevokedAtIsNullAndExpiresAtAfter(UUID userId, UUID patientId, Instant now);
    List<BreakGlassGrant> findByFacilityIdAndReviewedAtIsNullOrderByGrantedAtDesc(UUID facilityId);
}
