package app.hms.patient.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "dsar_request")
@Getter
@Setter
public class DsarRequest {
    @Id private UUID id;
    private UUID patientId;
    private String type;
    private String status = "OPEN";
    private String details;
    private Instant requestedAt = Instant.now();
    private Instant dueAt;
    private Instant completedAt;
    private UUID handledBy;
    private String outcomeNote;
}
