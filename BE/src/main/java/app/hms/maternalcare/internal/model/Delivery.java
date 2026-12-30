package app.hms.maternalcare.internal.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "delivery")
@Getter
@Setter
public class Delivery {
    @Id private UUID id;
    private UUID episodeId;
    private UUID patientId;
    private UUID facilityId;
    private Instant deliveredAt;
    private String mode;
    private String outcome;
    private Integer bloodLossMl;
    private String complications;
    private UUID attendedBy;
    private Instant createdAt = Instant.now();
}
