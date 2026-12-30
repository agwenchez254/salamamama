package app.hms.appointment.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    @Query("""
            select count(a) > 0 from Appointment a
            where a.status in ('BOOKED','CHECKED_IN') and a.id <> :excludeId
              and (a.practitionerId = :practitionerId or a.patientId = :patientId)
              and a.startAt < :endAt and a.endAt > :startAt
            """)
    boolean hasConflict(@Param("practitionerId") UUID practitionerId, @Param("patientId") UUID patientId,
                        @Param("startAt") Instant startAt, @Param("endAt") Instant endAt, @Param("excludeId") UUID excludeId);

    @Query("""
            select a from Appointment a
            where a.facilityId = :facilityId and a.startAt >= :from and a.startAt < :to
              and (:practitionerId is null or a.practitionerId = :practitionerId)
              and (:patientId is null or a.patientId = :patientId)
            order by a.startAt
            """)
    List<Appointment> find(@Param("facilityId") UUID facilityId, @Param("from") Instant from, @Param("to") Instant to,
                           @Param("practitionerId") UUID practitionerId, @Param("patientId") UUID patientId);
}
