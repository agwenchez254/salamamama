package app.hms.maternalcare.internal.model;

import app.hms.maternalcare.internal.domain.PostpartumType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "postpartum_visit")
@Getter
@Setter
public class PostpartumVisit {
    public enum Status { SCHEDULED, COMPLETED, OVERDUE, MISSED }

    @Id private UUID id;
    private UUID episodeId;
    private UUID patientId;
    private UUID facilityId;
    @Enumerated(EnumType.STRING) private PostpartumType type;
    private Instant dueAt;
    private Instant windowEnd;
    @Enumerated(EnumType.STRING) private Status status = Status.SCHEDULED;
    private Instant completedAt;
    private Short systolic;
    private Short diastolic;
    private String lochia;
    private String woundStatus;
    private String lactationNotes;
    private Boolean contraceptionCounselled;
    private String contraceptionMethod;
    private String notes;
    private UUID completedBy;
    private UUID overdueEscalationId;
    @Version private long version;
}
