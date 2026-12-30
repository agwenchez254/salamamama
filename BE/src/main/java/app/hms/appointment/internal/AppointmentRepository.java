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

    @Query("""
            select a from Appointment a
            where a.practitionerId = :practitionerId and a.status in ('BOOKED','CHECKED_IN')
              and a.startAt < :to and a.endAt > :from
            order by a.startAt
            """)
    List<Appointment> blockingFor(@Param("practitionerId") UUID practitionerId, @Param("from") Instant from, @Param("to") Instant to);

    /** Every appointment of one practitioner starting in [from, to), any status. */
    @Query("""
            select a from Appointment a
            where a.facilityId = :facilityId and a.practitionerId = :practitionerId and a.startAt >= :from and a.startAt < :to
            order by a.startAt
            """)
    List<Appointment> forPractitioner(@Param("facilityId") UUID facilityId, @Param("practitionerId") UUID practitionerId,
                                      @Param("from") Instant from, @Param("to") Instant to);

    /** Appointments that count as "attended": completed, or checked in, and already started. */
    @Query("""
            select a from Appointment a
            where a.facilityId = :facilityId and a.practitionerId = :practitionerId
              and a.status in ('COMPLETED','CHECKED_IN') and a.startAt < :now
            """)
    List<Appointment> attendedBy(@Param("facilityId") UUID facilityId, @Param("practitionerId") UUID practitionerId, @Param("now") Instant now);

    List<Appointment> findByPatientIdOrderByStartAtDesc(UUID patientId);
}
