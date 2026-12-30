package app.hms.appointment.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One recurring weekly duty window for a practitioner (local wall-clock time). */
@Entity
@Table(name = "duty_shift")
@Getter
@Setter
public class DutyShift {
    @Id private UUID id;
    private UUID facilityId;
    private UUID userId;
    private short dayOfWeek;
    private short startMinute;
    private short endMinute;
    private UUID createdBy;
    private Instant createdAt = Instant.now();

    public LocalTime startTime() { return LocalTime.ofSecondOfDay(startMinute * 60L); }
    public LocalTime endTime() { return endMinute >= 1440 ? LocalTime.MAX.withNano(0) : LocalTime.ofSecondOfDay(endMinute * 60L); }
}
