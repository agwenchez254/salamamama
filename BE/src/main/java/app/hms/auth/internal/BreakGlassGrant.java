package app.hms.auth.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "break_glass_grant")
@Getter
@Setter
public class BreakGlassGrant {
    @Id private UUID id;
    private UUID userId;
    private UUID facilityId;
    private UUID patientId;
    private String justification;
    private Instant grantedAt = Instant.now();
    private Instant expiresAt;
    private Instant revokedAt;
    private UUID reviewedBy;
    private Instant reviewedAt;
}
