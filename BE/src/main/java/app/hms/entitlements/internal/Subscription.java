package app.hms.entitlements.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "subscription")
@Getter
@Setter
public class Subscription {
    @Id private UUID id;
    private UUID facilityId;
    private String feature;
    private String status = "ACTIVE";
    private Instant startsAt = Instant.now();
    private Instant endsAt;
    private UUID updatedBy;
    private Instant updatedAt = Instant.now();

    public boolean isActiveAt(Instant t) {
        return "ACTIVE".equals(status) && !startsAt.isAfter(t) && (endsAt == null || endsAt.isAfter(t));
    }
}
