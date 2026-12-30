package app.hms.entitlements.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
    Optional<Subscription> findByFacilityIdAndFeature(UUID facilityId, String feature);
    List<Subscription> findByFacilityId(UUID facilityId);
}
