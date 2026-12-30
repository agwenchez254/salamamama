package app.hms.patient.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EncounterRepository extends JpaRepository<Encounter, UUID> {

    record QueueRow(UUID encounterId, UUID patientId, String mrn, String givenName, String familyName, short priority,
                    Encounter.Status status, Instant startedAt, UUID wardId, String chiefComplaint) {}

    @Query("""
            select new app.hms.patient.internal.EncounterRepository$QueueRow(e.id, p.id, p.mrn, p.givenName, p.familyName,
                   e.priority, e.status, e.startedAt, e.wardId, e.chiefComplaint)
            from Encounter e join Patient p on p.id = e.patientId
            where e.facilityId = :facilityId
              and (:wardId is null or e.wardId = :wardId)
              and e.status in :statuses
            """)
    Page<QueueRow> queue(@Param("facilityId") UUID facilityId, @Param("wardId") UUID wardId,
                         @Param("statuses") Collection<Encounter.Status> statuses, Pageable pageable);
}
