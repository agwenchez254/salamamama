package app.hms.auth;

import java.time.Instant;
import java.util.UUID;

/** Domain event: emergency access was invoked. Consumers alert privacy officers (pager/email/SIEM). */
public record BreakGlassActivated(UUID grantId, UUID userId, String username, UUID patientId, String justification, Instant expiresAt) {}
