package app.hms.appointment.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A date a practitioner is away. It cancels that date's shifts. */
@Entity
@Table(name = "duty_off")
@Getter
@Setter
public class DutyOff {
    @Id private UUID id;
    private UUID facilityId;
    private UUID userId;
    private LocalDate offDate;
    private String reason;
    private UUID createdBy;
    private Instant createdAt = Instant.now();
}
