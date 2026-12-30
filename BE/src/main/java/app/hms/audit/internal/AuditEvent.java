package app.hms.audit.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "audit_event")
@Getter
@Setter
public class AuditEvent {
    @Id private UUID id;
    @Column(name = "occurred_at", insertable = false, updatable = false) private Instant occurredAt;
    private UUID actorId;
    private String actorUsername;
    private String actorRoles;
    private String action;
    private String resourceType;
    private String resourceId;
    private UUID patientId;
    private String outcome;
    private String reason;
    private String sourceIp;
    private String userAgent;
    private String beforeState;
    private String afterState;
    private boolean breakGlass;
    private String correlationId;
}
