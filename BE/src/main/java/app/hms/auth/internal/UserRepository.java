package app.hms.auth.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface UserRepository extends JpaRepository<UserAccount, UUID> {
    Optional<UserAccount> findByUsernameIgnoreCase(String username);

    java.util.List<UserAccount> findByFacilityIdAndEnabledTrueOrderByFullName(UUID facilityId);
}
