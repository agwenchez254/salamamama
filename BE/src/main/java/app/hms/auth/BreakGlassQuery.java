package app.hms.auth;

import java.util.UUID;

/** Public API used by other modules' access policies. */
public interface BreakGlassQuery {
    boolean hasActiveGrant(UUID userId, UUID patientId);
}
