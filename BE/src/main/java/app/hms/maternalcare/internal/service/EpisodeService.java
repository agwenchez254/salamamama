package app.hms.maternalcare.internal.service;

import app.hms.maternalcare.internal.domain.AncSchedule;
import app.hms.maternalcare.internal.domain.EddCalculator;
import app.hms.maternalcare.internal.domain.RedFlagEvaluator;
import app.hms.maternalcare.internal.domain.RiskFlag;
import app.hms.maternalcare.internal.model.AncVisit;
import app.hms.maternalcare.internal.model.ClinicalObservation;
import app.hms.maternalcare.internal.model.ImmunizationRecord;
import app.hms.maternalcare.internal.model.PregnancyEpisode;
import app.hms.maternalcare.internal.model.Repositories;
import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.coding.CodeableConcept;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EpisodeService {
    public record OpenCmd(UUID patientId, LocalDate lmp, LocalDate ultrasoundEdd, int gravida, int parity, int abortions, Set<RiskFlag> riskFlags) {}
    public record AncCmd(BigDecimal fundalHeightCm, Short fetalHeartRate, String fetalMovement, String presentation, String notes,
                         Integer systolic, Integer diastolic) {}

    private final Repositories.Episodes episodes;
    private final Repositories.AncVisits visits;
    private final Repositories.Immunizations immunizations;
    private final ObservationService observations;
    private final EscalationService escalations;
    private final PatientAccess patients;

    EpisodeService(Repositories.Episodes episodes, Repositories.AncVisits visits, Repositories.Immunizations immunizations,
                   ObservationService observations, EscalationService escalations, PatientAccess patients) {
        this.episodes = episodes; this.visits = visits; this.immunizations = immunizations; this.observations = observations;
        this.escalations = escalations; this.patients = patients;
    }

    @Transactional
    public PregnancyEpisode open(OpenCmd c) {
        var p = patients.requireAccessible(c.patientId(), AccessScope.CLINICAL);
        if (!"female".equalsIgnoreCase(p.sex())) throw ApiException.unprocessable("sex", "Pregnancy episodes require a female patient record");
        if (episodes.existsByPatientIdAndStatus(c.patientId(), PregnancyEpisode.Status.ACTIVE)) {
            throw ApiException.conflict("active-episode", "The patient already has an active pregnancy episode");
        }
        if (c.gravida() < 1 || c.gravida() < c.parity() + c.abortions() + 1) {
            throw ApiException.unprocessable("gpa", "Gravida must be at least parity + abortions + 1 (current pregnancy)");
        }
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate edd;
        PregnancyEpisode.EddMethod method;
        if (c.ultrasoundEdd() != null) { edd = c.ultrasoundEdd(); method = PregnancyEpisode.EddMethod.ULTRASOUND; }
        else if (c.lmp() != null) {
            if (c.lmp().isAfter(today)) throw ApiException.unprocessable("lmp", "LMP cannot be in the future");
            edd = EddCalculator.fromLmp(c.lmp()); method = PregnancyEpisode.EddMethod.LMP_NAEGELE;
        } else throw ApiException.unprocessable("dating", "Provide an LMP or an ultrasound EDD");
        int ga = EddCalculator.gestationalDays(edd, today);
        if (ga < 0 || ga > 300) throw ApiException.unprocessable("dating", "Dating gives an implausible gestational age (" + ga + " days)");

        var ep = new PregnancyEpisode();
        ep.setId(UUID.randomUUID());
        ep.setPatientId(c.patientId());
        ep.setFacilityId(p.facilityId());
        ep.setLmp(c.lmp());
        ep.setEdd(edd);
        ep.setEddMethod(method);
        ep.setGravida((short) c.gravida());
        ep.setParity((short) c.parity());
        ep.setAbortions((short) c.abortions());
        ep.setCreatedBy(CurrentUser.require().id());
        if (c.riskFlags() != null) ep.getRiskFlags().addAll(c.riskFlags());
        episodes.save(ep);

        for (var contact : AncSchedule.plan(edd, today)) {
            var v = new AncVisit();
            v.setId(UUID.randomUUID());
            v.setEpisodeId(ep.getId());
            v.setVisitNumber((short) contact.number());
            v.setScheduledDate(contact.date());
            visits.save(v);
        }
        // Maternal tetanus-diphtheria reminders (LOCAL code: TODO map to national schedule / CVX).
        for (int dose = 1; dose <= 2; dose++) {
            var im = new ImmunizationRecord();
            im.setId(UUID.randomUUID());
            im.setPatientId(c.patientId());
            im.setVaccine(CodeableConcept.local("Td", "Tetanus-diphtheria toxoid"));
            im.setDoseNumber((short) dose);
            im.setDueDate(today.plusDays(dose == 1 ? 0 : 28));
            im.setOrigin("MATERNAL");
            immunizations.save(im);
        }
        return ep;
    }

    @Transactional(readOnly = true)
    public PregnancyEpisode get(UUID id) {
        var ep = episodes.findById(id).orElseThrow(() -> ApiException.notFound("Episode", id));
        patients.requireAccessible(ep.getPatientId(), AccessScope.CLINICAL);
        return ep;
    }

    @Transactional(readOnly = true)
    public List<PregnancyEpisode> forPatient(UUID patientId) {
        patients.requireAccessible(patientId, AccessScope.CLINICAL);
        return episodes.findByPatientIdOrderByCreatedAtDesc(patientId);
    }

    @Transactional(readOnly = true)
    public List<AncVisit> ancVisits(UUID episodeId) { get(episodeId); return visits.findByEpisodeIdOrderByVisitNumber(episodeId); }

    @Transactional
    public AncVisit completeAnc(UUID episodeId, UUID visitId, AncCmd c) {
        var ep = get(episodeId);
        if (ep.getStatus() != PregnancyEpisode.Status.ACTIVE) throw ApiException.conflict("bad-state", "Episode is not active");
        var v = visits.findById(visitId).orElseThrow(() -> ApiException.notFound("ANC visit", visitId));
        if (!v.getEpisodeId().equals(episodeId)) throw ApiException.badRequest("episode-mismatch", "Visit belongs to another episode");
        if (v.getStatus() != AncVisit.Status.SCHEDULED && v.getStatus() != AncVisit.Status.MISSED) {
            throw ApiException.conflict("bad-state", "Visit is already " + v.getStatus());
        }
        Instant now = Instant.now();
        v.setStatus(AncVisit.Status.COMPLETED);
        v.setPerformedAt(now);
        v.setPerformedBy(CurrentUser.require().id());
        v.setGestationalDays(EddCalculator.gestationalDays(ep.getEdd(), LocalDate.now(ZoneOffset.UTC)));
        v.setFundalHeightCm(c.fundalHeightCm());
        v.setFetalHeartRate(c.fetalHeartRate());
        v.setFetalMovement(c.fetalMovement());
        v.setPresentation(c.presentation());
        v.setNotes(c.notes());
        if (c.systolic() != null && c.diastolic() != null) {
            observations.recordBloodPressure(ep.getPatientId(), ep.getId(), null, c.systolic(), c.diastolic(), now,
                    ClinicalObservation.Source.MANUAL, "anc-visit-" + v.getVisitNumber(), ep.getFacilityId());
        }
        if (c.fetalHeartRate() != null) {
            observations.recordInternal(new ObservationService.Cmd(ep.getPatientId(), ep.getId(), null, "exam",
                    CodeableConcept.loinc(RedFlagEvaluator.LOINC_FETAL_HEART_RATE, "Fetal Heart rate"), BigDecimal.valueOf(c.fetalHeartRate()),
                    "/min", null, now, ClinicalObservation.Source.MANUAL, "anc-visit-" + v.getVisitNumber()), ep.getFacilityId());
        }
        if ("REDUCED".equals(c.fetalMovement()) || "ABSENT".equals(c.fetalMovement())) {
            escalations.raise(new EscalationService.Cmd(ep.getPatientId(), ep.getId(), ep.getFacilityId(), app.hms.maternalcare.internal.model.Escalation.SourceType.SYMPTOM,
                    v.getId(), "ABSENT".equals(c.fetalMovement()) ? app.hms.maternalcare.internal.domain.Severity.EMERGENT : app.hms.maternalcare.internal.domain.Severity.URGENT,
                    c.fetalMovement().charAt(0) + c.fetalMovement().substring(1).toLowerCase() + " fetal movement at ANC contact " + v.getVisitNumber(), "fm-" + v.getId()));
        }
        return v;
    }

    /** Scheduler hook: ANC contacts more than 14 days overdue are recorded as MISSED (still completable late). */
    @Transactional
    public int markMissedAnc(LocalDate today) {
        var overdue = visits.findByStatusAndScheduledDateBefore(AncVisit.Status.SCHEDULED, today.minusDays(14));
        overdue.forEach(v -> v.setStatus(AncVisit.Status.MISSED));
        return overdue.size();
    }

    @Transactional
    public PregnancyEpisode addRiskFlag(UUID episodeId, RiskFlag flag) {
        var ep = get(episodeId);
        ep.getRiskFlags().add(flag);
        return ep;
    }

    @Transactional
    public PregnancyEpisode terminate(UUID episodeId) {
        var ep = get(episodeId);
        ep.moveTo(PregnancyEpisode.Status.TERMINATED);
        return ep;
    }
}
