package app.hms.auth;

import app.hms.shared.security.Role;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Public API for modules that need staff names and roles (duty roster, booking). Never exposes credentials. */
public interface StaffDirectory {
    /** {@code role} is the user's first clinical role, or any role for non-clinical users (null when none). */
    record Staff(UUID id, String fullName, Role role, UUID facilityId) {}

    /** An enabled OB_GYN / MIDWIFE / NURSE with this id, whatever facility they work in (callers must compare facilityId). */
    Optional<Staff> clinician(UUID userId);

    /** Names and roles for the given ids (unknown ids are simply absent). */
    Map<UUID, Staff> byIds(Collection<UUID> ids);
}
