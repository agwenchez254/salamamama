package app.hms.auth.internal;

import app.hms.audit.AuditService;
import app.hms.shared.security.Role;
import app.hms.shared.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    public record UserView(UUID id, String username, String fullName, Set<Role> roles, UUID facilityId, UUID patientId) {}
    public record Tokens(String accessToken, String refreshToken, long expiresInSeconds, UserView user) {}

    private static final SecureRandom RNG = new SecureRandom();
    // Pre-computed hash so unknown usernames cost the same as wrong passwords (timing side channel).
    private final String dummyHash;

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwt;
    private final SecurityProperties props;
    private final AuditService audit;

    AuthService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder encoder, JwtEncoder jwt,
                SecurityProperties props, AuditService audit) {
        this.users = users; this.refreshTokens = refreshTokens; this.encoder = encoder; this.jwt = jwt;
        this.props = props; this.audit = audit;
        this.dummyHash = encoder.encode("not-a-real-password");
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "invalid-credentials", "Invalid username or password");
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Tokens login(String username, String password) {
        Instant now = Instant.now();
        var user = users.findByUsernameIgnoreCase(username).orElse(null);
        if (user == null) {
            encoder.matches(password, dummyHash);
            audit.event("LOGIN_FAILED", "User").actorName(username).outcome("FAILURE").reason("unknown user").commit();
            throw invalid();
        }
        if (!user.isEnabled() || user.isLocked(now)) {
            audit.event("LOGIN_FAILED", "User").resource(user.getId()).actorName(username).outcome("DENIED")
                    .reason(user.isEnabled() ? "account locked" : "account disabled").commit();
            throw invalid();
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            user.setFailedAttempts(user.getFailedAttempts() + 1);
            if (user.getFailedAttempts() >= props.maxFailedLogins()) {
                user.setLockedUntil(now.plus(props.lockout()));
                user.setFailedAttempts(0);
            }
            audit.event("LOGIN_FAILED", "User").resource(user.getId()).actorName(username).outcome("FAILURE")
                    .reason("bad password").commit();
            throw invalid();
        }
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        audit.event("LOGIN", "User").resource(user.getId()).actorName(username).commit();
        return issue(user);
    }

    /** Refresh-token rotation: the presented token is revoked; reuse of a revoked token revokes all sessions. */
    @Transactional(noRollbackFor = ApiException.class)
    public Tokens refresh(String rawToken) {
        var stored = refreshTokens.findByTokenHash(sha256(rawToken)).orElseThrow(AuthService::invalid);
        Instant now = Instant.now();
        if (stored.getRevokedAt() != null) {
            revokeAll(stored.getUserId(), now);
            audit.event("REFRESH_REUSE", "User").resource(stored.getUserId()).outcome("DENIED")
                    .reason("revoked refresh token replayed; all sessions revoked").commit();
            throw invalid();
        }
        if (stored.getExpiresAt().isBefore(now)) throw invalid();
        var user = users.findById(stored.getUserId()).orElseThrow(AuthService::invalid);
        if (!user.isEnabled() || user.isLocked(now)) throw invalid();
        stored.setRevokedAt(now);
        return issue(user);
    }

    @Transactional
    public void logout(String rawToken) {
        refreshTokens.findByTokenHash(sha256(rawToken)).ifPresent(t -> { if (t.getRevokedAt() == null) t.setRevokedAt(Instant.now()); });
    }

    private void revokeAll(UUID userId, Instant now) {
        refreshTokens.findAll().stream()
                .filter(t -> t.getUserId().equals(userId) && t.getRevokedAt() == null)
                .forEach(t -> t.setRevokedAt(now));
    }

    private Tokens issue(UserAccount u) {
        Instant now = Instant.now();
        Instant exp = now.plus(props.accessTokenTtl());
        var claims = JwtClaimsSet.builder().issuer("hms").subject(u.getId().toString()).issuedAt(now).expiresAt(exp)
                .claim("username", u.getUsername())
                .claim("roles", u.getRoles().stream().map(Enum::name).sorted().toList());
        if (u.getFacilityId() != null) claims.claim("fid", u.getFacilityId().toString());
        if (u.getPatientId() != null) claims.claim("pid", u.getPatientId().toString());
        String access = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();

        byte[] raw = new byte[32];
        RNG.nextBytes(raw);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        var rt = new RefreshToken();
        rt.setId(UUID.randomUUID());
        rt.setUserId(u.getId());
        rt.setTokenHash(sha256(refresh));
        rt.setExpiresAt(now.plus(props.refreshTokenTtl()));
        refreshTokens.save(rt);
        return new Tokens(access, refresh, props.accessTokenTtl().toSeconds(), view(u));
    }

    public UserView view(UserAccount u) {
        return new UserView(u.getId(), u.getUsername(), u.getFullName(), Set.copyOf(u.getRoles()), u.getFacilityId(), u.getPatientId());
    }

    @Transactional(readOnly = true)
    public UserView me(UUID id) {
        return users.findById(id).map(this::view).orElseThrow(() -> ApiException.notFound("User", id));
    }

    /** A clinician a patient can be booked with. Only id, name and clinical role are exposed. */
    public record Practitioner(UUID id, String fullName, Role role) {}

    /** Clinical staff of the caller's own facility, for booking screens. */
    @Transactional(readOnly = true)
    public java.util.List<Practitioner> practitioners(UUID facilityId) {
        if (facilityId == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        return users.findByFacilityIdAndEnabledTrueOrderByFullName(facilityId).stream()
                .flatMap(u -> u.getRoles().stream().filter(Role::isClinical).findFirst().stream().map(r -> new Practitioner(u.getId(), u.getFullName(), r)))
                .toList();
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
