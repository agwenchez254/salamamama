package app.hms.appointment.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DutyShiftRepository extends JpaRepository<DutyShift, UUID> {
    List<DutyShift> findByFacilityIdOrderByDayOfWeekAscStartMinuteAsc(UUID facilityId);

    List<DutyShift> findByFacilityIdAndUserIdOrderByDayOfWeekAscStartMinuteAsc(UUID facilityId, UUID userId);

    List<DutyShift> findByFacilityIdAndDayOfWeek(UUID facilityId, short dayOfWeek);

    List<DutyShift> findByUserIdAndDayOfWeek(UUID userId, short dayOfWeek);
}
