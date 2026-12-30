package app.hms.maternalcare.internal.model;

import app.hms.maternalcare.internal.domain.EpdsScorer;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "epds_screening")
@Getter
@Setter
public class EpdsScreening {
    public enum Phase { ANTENATAL, POSTNATAL }

    @Id private UUID id;
    private UUID patientId;
    private UUID episodeId;
    @Enumerated(EnumType.STRING) private Phase phase;
    private Instant administeredAt;
    private UUID administeredBy;
    @JdbcTypeCode(SqlTypes.ARRAY) private short[] answers;
    private short totalScore;
    private boolean selfHarmFlag;
    @Enumerated(EnumType.STRING) private EpdsScorer.Risk riskLevel;
    private UUID escalationId;
}
