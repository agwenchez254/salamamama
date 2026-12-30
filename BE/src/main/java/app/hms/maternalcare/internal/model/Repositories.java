package app.hms.maternalcare.internal.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data repositories for the maternal care aggregates. */
public final class Repositories {
    private Repositories() {}

    public interface Episodes extends JpaRepository<PregnancyEpisode, UUID> {
        List<PregnancyEpisode> findByPatientIdOrderByCreatedAtDesc(UUID patientId);
        boolean existsByPatientIdAndStatus(UUID patientId, PregnancyEpisode.Status status);
    }

    public interface AncVisits extends JpaRepository<AncVisit, UUID> {
        List<AncVisit> findByEpisodeIdOrderByVisitNumber(UUID episodeId);
        List<AncVisit> findByStatusAndScheduledDateBefore(AncVisit.Status status, LocalDate before);
    }

    public interface Observations extends JpaRepository<ClinicalObservation, UUID> {
        List<ClinicalObservation> findByPatientIdOrderByEffectiveAtDesc(UUID patientId);
        List<ClinicalObservation> findByEpisodeIdOrderByEffectiveAtDesc(UUID episodeId);
    }

    public interface Escalations extends JpaRepository<Escalation, UUID> {
        Optional<Escalation> findByIdempotencyKey(String key);
        List<Escalation> findByEpisodeIdOrderByRaisedAtDesc(UUID episodeId);

        @Query("""
                select e from Escalation e
                where e.facilityId = :facilityId and e.status in :statuses and e.severity in :severities
                """)
        Page<Escalation> queue(@Param("facilityId") UUID facilityId, @Param("statuses") Collection<Escalation.Status> statuses,
                               @Param("severities") Collection<app.hms.maternalcare.internal.domain.Severity> severities, Pageable pageable);
    }

    public interface Referrals extends JpaRepository<Referral, UUID> {
        List<Referral> findByEpisodeIdOrderByRequestedAtDesc(UUID episodeId);
        List<Referral> findByPatientIdOrderByRequestedAtDesc(UUID patientId);
    }

    public interface Epds extends JpaRepository<EpdsScreening, UUID> {
        List<EpdsScreening> findByEpisodeIdOrderByAdministeredAtDesc(UUID episodeId);
    }

    public interface Deliveries extends JpaRepository<Delivery, UUID> {
        Optional<Delivery> findByEpisodeId(UUID episodeId);
    }

    public interface Newborns extends JpaRepository<Newborn, UUID> {
        List<Newborn> findByDeliveryId(UUID deliveryId);
    }

    public interface PostpartumVisits extends JpaRepository<PostpartumVisit, UUID> {
        List<PostpartumVisit> findByEpisodeIdOrderByDueAt(UUID episodeId);
        List<PostpartumVisit> findByStatusInAndWindowEndBefore(Collection<PostpartumVisit.Status> statuses, Instant before);
    }

    public interface Immunizations extends JpaRepository<ImmunizationRecord, UUID> {
        List<ImmunizationRecord> findByPatientIdOrderByDueDate(UUID patientId);
        List<ImmunizationRecord> findByPatientIdAndStatusAndDueDateBefore(UUID patientId, ImmunizationRecord.Status status, LocalDate before);
    }
}
