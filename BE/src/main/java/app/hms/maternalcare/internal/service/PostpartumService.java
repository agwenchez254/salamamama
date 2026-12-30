package app.hms.maternalcare.internal.service;

import app.hms.maternalcare.internal.domain.RedFlagEvaluator;
import app.hms.maternalcare.internal.domain.Severity;
import app.hms.maternalcare.internal.model.ClinicalObservation;
import app.hms.maternalcare.internal.model.Escalation;
import app.hms.maternalcare.internal.model.ImmunizationRecord;
import app.hms.maternalcare.internal.model.PostpartumVisit;
import app.hms.maternalcare.internal.model.PregnancyEpisode;
import app.hms.maternalcare.internal.model.Repositories;
import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PostpartumService {
    public record CompleteCmd(Integer systolic, Integer diastolic, String lochia, String woundStatus, String lactationNotes,
                              Boolean contraceptionCounselled, String contraceptionMethod, String notes) {}

    private static final Logger log = LoggerFactory.getLogger(PostpartumService.class);

    private final Repositories.PostpartumVisits visits;
    private final Repositories.Episodes episodes;
    private final Repositories.Immunizations immunizations;
    private final ObservationService observations;
    private final EscalationService escalations;
    private final PatientAccess patients;

    PostpartumService(Repositories.PostpartumVisits visits, Repositories.Episodes episodes, Repositories.Immunizations immunizations,
                      ObservationService observations, EscalationService escalations, PatientAccess patients) {
        this.visits = visits; this.episodes = episodes; this.immunizations = immunizations;
        this.observations = observations; this.escalations = escalations; this.patients = patients;
    }

    @Transactional(readOnly = true)
    public List<PostpartumVisit> forEpisode(UUID episodeId) {
        var ep = episodes.findById(episodeId).orElseThrow(() -> ApiException.notFound("Episode", episodeId));
        patients.requireAccessible(ep.getPatientId(), AccessScope.CLINICAL);
        return visits.findByEpisodeIdOrderByDueAt(episodeId);
    }

    /** Late completion is allowed (OVERDUE/MISSED) and resolves the overdue escalation automatically. */
    @Transactional
    public PostpartumVisit complete(UUID visitId, CompleteCmd c) {
        var v = visits.findById(visitId).orElseThrow(() -> ApiException.notFound("Postpartum visit", visitId));
        var p = patients.requireAccessible(v.getPatientId(), AccessScope.CLINICAL);
        if (v.getStatus() == PostpartumVisit.Status.COMPLETED) throw ApiException.conflict("bad-state", "Visit already completed");
        if ((c.systolic() == null) != (c.diastolic() == null)) throw ApiException.unprocessable("bp", "Provide both systolic and diastolic");
        Instant now = Instant.now();
        v.setStatus(PostpartumVisit.Status.COMPLETED);
        v.setCompletedAt(now);
        v.setCompletedBy(CurrentUser.require().id());
        v.setLochia(c.lochia());
        v.setWoundStatus(c.woundStatus());
        v.setLactationNotes(c.lactationNotes());
        v.setContraceptionCounselled(c.contraceptionCounselled());
        v.setContraceptionMethod(c.contraceptionMethod());
        v.setNotes(c.notes());
        if (c.systolic() != null) {
            v.setSystolic(c.systolic().shortValue());
            v.setDiastolic(c.diastolic().shortValue());
            observations.recordBloodPressure(v.getPatientId(), v.getEpisodeId(), null, c.systolic(), c.diastolic(), now,
                    ClinicalObservation.Source.MANUAL, "postpartum-" + v.getType(), p.facilityId());
        }
        RedFlagEvaluator.lochia(c.lochia()).ifPresent(f -> flag(v, f, "lochia"));
        RedFlagEvaluator.wound(c.woundStatus()).ifPresent(f -> flag(v, f, "wound"));
        escalations.autoResolve(v.getOverdueEscalationId(), "Visit completed " + now);

        if (v.getType() == app.hms.maternalcare.internal.domain.PostpartumType.W6) {
            episodes.findById(v.getEpisodeId()).ifPresent(ep -> { if (ep.getStatus().canMoveTo(PregnancyEpisode.Status.CLOSED)) ep.moveTo(PregnancyEpisode.Status.CLOSED); });
        }
        return v;
    }

    private void flag(PostpartumVisit v, RedFlagEvaluator.Flag f, String what) {
        escalations.raise(new EscalationService.Cmd(v.getPatientId(), v.getEpisodeId(), v.getFacilityId(), Escalation.SourceType.POSTPARTUM_VISIT,
                v.getId(), f.severity(), f.reason(), "ppv-" + v.getId() + "-" + what));
    }

    /** Scheduler entry: flips SCHEDULED→OVERDUE (+routine escalation) and OVERDUE→MISSED (+urgent escalation). No user context needed. */
    @Transactional
    public int scanOverdue(Instant now) {
        int changed = 0;
        for (var v : visits.findByStatusInAndWindowEndBefore(EnumSet.of(PostpartumVisit.Status.SCHEDULED, PostpartumVisit.Status.OVERDUE), now)) {
            boolean missed = v.getWindowEnd().plus(Duration.ofDays(14)).isBefore(now);
            if (missed) {
                v.setStatus(PostpartumVisit.Status.MISSED);
                escalations.raise(new EscalationService.Cmd(v.getPatientId(), v.getEpisodeId(), v.getFacilityId(), Escalation.SourceType.OVERDUE_VISIT,
                        v.getId(), Severity.URGENT, "Postpartum " + v.getType() + " visit missed (window ended " + v.getWindowEnd() + ")", "ppv-missed-" + v.getId()));
                changed++;
            } else if (v.getStatus() == PostpartumVisit.Status.SCHEDULED) {
                v.setStatus(PostpartumVisit.Status.OVERDUE);
                var esc = escalations.raise(new EscalationService.Cmd(v.getPatientId(), v.getEpisodeId(), v.getFacilityId(), Escalation.SourceType.OVERDUE_VISIT,
                        v.getId(), Severity.ROUTINE, "Postpartum " + v.getType() + " visit overdue (due " + v.getDueAt() + ")", "ppv-overdue-" + v.getId()));
                v.setOverdueEscalationId(esc.getId());
                changed++;
            }
        }
        if (changed > 0) log.info("Postpartum overdue scan updated {} visits", changed);
        return changed;
    }

    // ---- immunizations ----

    public record ImmunizationView(ImmunizationRecord record, boolean overdue) {}

    @Transactional(readOnly = true)
    public List<ImmunizationView> immunizationsFor(UUID patientId) {
        patients.requireAccessible(patientId, AccessScope.CLINICAL);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return immunizations.findByPatientIdOrderByDueDate(patientId).stream()
                .map(i -> new ImmunizationView(i, i.getStatus() == ImmunizationRecord.Status.DUE && i.getDueDate().isBefore(today))).toList();
    }

    @Transactional
    public ImmunizationRecord administer(UUID id, String lot) {
        var i = immunizations.findById(id).orElseThrow(() -> ApiException.notFound("Immunization", id));
        patients.requireAccessible(i.getPatientId(), AccessScope.CLINICAL);
        if (i.getStatus() != ImmunizationRecord.Status.DUE && i.getStatus() != ImmunizationRecord.Status.MISSED) {
            throw ApiException.conflict("bad-state", "Dose already " + i.getStatus());
        }
        i.setStatus(ImmunizationRecord.Status.COMPLETED);
        i.setAdministeredAt(Instant.now());
        i.setAdministeredBy(CurrentUser.require().id());
        i.setLotNumber(lot);
        return i;
    }
}
