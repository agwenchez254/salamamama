package app.hms.maternalcare.internal.model;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "anc_visit")
@Getter
@Setter
public class AncVisit {
    public enum Status { SCHEDULED, COMPLETED, MISSED, CANCELLED }

    @Id private UUID id;
    private UUID episodeId;
    private short visitNumber;
    private LocalDate scheduledDate;
    private Instant performedAt;
    @Enumerated(EnumType.STRING) private Status status = Status.SCHEDULED;
    private Integer gestationalDays;
    private BigDecimal fundalHeightCm;
    private Short fetalHeartRate;
    private String fetalMovement;
    private String presentation;
    private String notes;
    private UUID performedBy;
    @Version private long version;
}
