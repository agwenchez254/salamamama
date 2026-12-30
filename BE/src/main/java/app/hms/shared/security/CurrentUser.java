package app.hms.shared.security;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Immutable view of the authenticated principal, derived from JWT claims. */
public record CurrentUser(UUID id, String username, Set<Role> roles, UUID facilityId, UUID patientId) {

    public static CurrentUser require() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            throw new AuthenticationCredentialsNotFoundException("No authenticated user");
        }
        Set<Role> roles = jwt.getClaimAsStringList("roles").stream().map(Role::valueOf).collect(Collectors.toSet());
        return new CurrentUser(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("username"), roles,
                uuid(jwt.getClaimAsString("fid")), uuid(jwt.getClaimAsString("pid")));
    }

    public static CurrentUser orNull() {
        try { return require(); } catch (RuntimeException e) { return null; }
    }

    public boolean has(Role r) { return roles.contains(r); }
    public boolean hasAny(Role... rs) { for (Role r : rs) if (roles.contains(r)) return true; return false; }
    public boolean isClinical() { return roles.stream().anyMatch(Role::isClinical); }

    private static UUID uuid(String s) { return s == null || s.isBlank() ? null : UUID.fromString(s); }
}
