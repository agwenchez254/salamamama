package app.hms.auth.internal;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "hms.security")
public record SecurityProperties(String jwtSecret, Duration accessTokenTtl, Duration refreshTokenTtl, int maxFailedLogins,
                                 Duration lockout, Duration breakGlassTtl, List<String> corsOrigins) {}
