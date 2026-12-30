package app.hms.maternalcare.internal.service;

import app.hms.audit.AuditService;
import app.hms.maternalcare.internal.domain.RedFlagEvaluator;
import app.hms.maternalcare.internal.domain.RedFlagEvaluator.Flag;
import app.hms.maternalcare.internal.model.ClinicalObservation;
import app.hms.maternalcare.internal.model.Escalation;
import app.hms.maternalcare.internal.model.PregnancyEpisode;
import app.hms.maternalcare.internal.model.Repositories;
import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.coding.CodeableConcept;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ObservationService {
    public record Cmd(UUID patientId, UUID episodeId, UUID encounterId, String category, CodeableConcept code, BigDecimal value,
                      String unit, String text, Instant effectiveAt, ClinicalObservation.Source source, String sourceDetail) {}
    public record Recorded(List<ClinicalObservation> observations, List<Escalation> escalations) {}

    private static final Duration LATE_AFTER = Duration.ofHours(1);

    private final Repositories.Observations observations;
    private final Repositories.Episodes episodes;
    private final EscalationService escalations;
    private final PatientAccess patients;
    private final AuditService audit;

    ObservationService(Repositories.Observations observations, Repositories.Episodes episodes, EscalationService escalations,
                       PatientAccess patients, AuditService audit) {
        this.observations = observations; this.episodes = episodes; this.escalations = escalations; this.patients = patients; this.audit = audit;
    }

    @Transactional
    public Recorded record(Cmd c) {
        var p = patients.requireAccessible(c.patientId(), AccessScope.CLINICAL);
        return recordInternal(c, p.facilityId());
    }

    /** Called by other services in this module after they have authorised the patient. */
    @Transactional
    public Recorded recordInternal(Cmd c, UUID facilityId) {
        var obs = persist(c);
        List<ClinicalObservation> saved = List.of(obs);
        List<Escalation> raised = new ArrayList<>();
        if (obs.getValueNumeric() != null) {
            RedFlagEvaluator.numeric(c.code().code(), obs.getValueNumeric(), obs.getValueUnit())
                    .ifPresent(f -> raised.add(applyFlag(f, obs, facilityId, "obs-" + obs.getId())));
        }
        return new Recorded(saved, raised);
    }

    /** Records systolic + diastolic as two linked observations and evaluates the pair once. */
    @Transactional
    public Recorded recordBloodPressure(UUID patientId, UUID episodeId, UUID encounterId, int systolic, int diastolic, Instant effectiveAt,
                                        ClinicalObservation.Source source, String sourceDetail, UUID facilityIdOrNull) {
        UUID facilityId = facilityIdOrNull != null ? facilityIdOrNull : patients.requireAccessible(patientId, AccessScope.CLINICAL).facilityId();
        if (systolic < 40 || systolic > 300 || diastolic < 20 || diastolic > 200 || diastolic >= systolic) {
            throw ApiException.unprocessable("bp-range", "Implausible blood pressure values");
        }
        var sys = persist(new Cmd(patientId, episodeId, encounterId, "vital-signs", CodeableConcept.loinc(RedFlagEvaluator.LOINC_SYSTOLIC, "Systolic blood pressure"),
                BigDecimal.valueOf(systolic), "mm[Hg]", null, effectiveAt, source, sourceDetail));
        var dia = persist(new Cmd(patientId, episodeId, encounterId, "vital-signs", CodeableConcept.loinc(RedFlagEvaluator.LOINC_DIASTOLIC, "Diastolic blood pressure"),
                BigDecimal.valueOf(diastolic), "mm[Hg]", null, effectiveAt, source, sourceDetail));
        List<Escalation> raised = new ArrayList<>();
        RedFlagEvaluator.bloodPressure(systolic, diastolic).ifPresent(f -> raised.add(applyFlag(f, sys, facilityId, "obs-" + sys.getId() + "-bp")));
        return new Recorded(List.of(sys, dia), raised);
    }

    /**
     * Addendum semantics: never overwrite. The original becomes AMENDED, a new FINAL row points at it, and the audit
     * trail captures before/after plus the mandatory reason. Corrected values are re-evaluated by the rules.
     */
    @Transactional
    public Recorded correct(UUID id, BigDecimal newValue, String newText, String reason) {
        var old = observations.findById(id).orElseThrow(() -> ApiException.notFound("Observation", id));
        var p = patients.requireAccessible(old.getPatientId(), AccessScope.CLINICAL);
        if (reason == null || reason.trim().length() < 5) throw ApiException.unprocessable("reason-required", "A correction reason is required");
        if (old.getStatus() != ClinicalObservation.Status.FINAL) throw ApiException.conflict("bad-state", "Only FINAL observations can be corrected");
        old.setStatus(ClinicalObservation.Status.AMENDED);
        var next = new ClinicalObservation();
        next.setId(UUID.randomUUID());
        copyContext(old, next);
        next.setValueNumeric(newValue);
        next.setValueText(newText);
        next.setSupersedesId(old.getId());
        next.setCorrectionReason(reason.trim());
        next.setRecordedBy(CurrentUser.require().id());
        next.setSource(ClinicalObservation.Source.MANUAL);
        next.setSourceDetail("correction");
        observations.save(next);
        audit.event("CORRECT", "Observation").resource(old.getId()).patient(old.getPatientId()).reason(reason)
                .diff(summary(old), summary(next)).commit();
        List<Escalation> raised = new ArrayList<>();
        if (newValue != null) {
            RedFlagEvaluator.numeric(old.getCode().code(), newValue, old.getValueUnit())
                    .ifPresent(f -> raised.add(applyFlag(f, next, p.facilityId(), "obs-" + next.getId())));
        }
        return new Recorded(List.of(next), raised);
    }

    @Transactional
    public ClinicalObservation markEnteredInError(UUID id, String reason) {
        var o = observations.findById(id).orElseThrow(() -> ApiException.notFound("Observation", id));
        patients.requireAccessible(o.getPatientId(), AccessScope.CLINICAL);
        if (reason == null || reason.trim().length() < 5) throw ApiException.unprocessable("reason-required", "A reason is required");
        if (o.getStatus() != ClinicalObservation.Status.FINAL) throw ApiException.conflict("bad-state", "Only FINAL observations can be withdrawn");
        o.setStatus(ClinicalObservation.Status.ENTERED_IN_ERROR);
        o.setCorrectionReason(reason.trim());
        audit.event("CORRECT", "Observation").resource(id).patient(o.getPatientId()).reason(reason).diff(summary(o), "ENTERED_IN_ERROR").commit();
        return o;
    }

    @Transactional(readOnly = true)
    public List<ClinicalObservation> forPatient(UUID patientId) {
        patients.requireAccessible(patientId, AccessScope.CLINICAL);
        return observations.findByPatientIdOrderByEffectiveAtDesc(patientId);
    }

    @Transactional(readOnly = true)
    public ClinicalObservation get(UUID id) {
        var o = observations.findById(id).orElseThrow(() -> ApiException.notFound("Observation", id));
        patients.requireAccessible(o.getPatientId(), AccessScope.CLINICAL);
        return o;
    }

    // ---- internals ----

    private ClinicalObservation persist(Cmd c) {
        if (c.value() == null && (c.text() == null || c.text().isBlank())) throw ApiException.unprocessable("value-required", "Observation needs a numeric or text value");
        if (c.value() != null && (c.unit() == null || c.unit().isBlank())) throw ApiException.unprocessable("unit-required", "Numeric observations require a UCUM unit");
        Instant now = Instant.now();
        Instant effective = c.effectiveAt() == null ? now : c.effectiveAt();
        if (effective.isAfter(now.plus(Duration.ofMinutes(5)))) throw ApiException.unprocessable("future", "Effective time cannot be in the future");
        UUID episodeId = c.episodeId();
        if (episodeId != null) {
            var ep = episodes.findById(episodeId).orElseThrow(() -> ApiException.notFound("Episode", episodeId));
            if (!ep.getPatientId().equals(c.patientId())) throw ApiException.badRequest("episode-mismatch", "Episode belongs to another patient");
        }
        var o = new ClinicalObservation();
        o.setId(UUID.randomUUID());
        o.setPatientId(c.patientId());
        o.setEpisodeId(episodeId);
        o.setEncounterId(c.encounterId());
        o.setCategory(c.category());
        o.setCode(c.code());
        o.setValueNumeric(c.value());
        o.setValueUnit(c.unit());
        o.setValueText(c.text());
        o.setEffectiveAt(effective);
        o.setIssuedAt(now);
        o.setLateArrival(Duration.between(effective, now).compareTo(LATE_AFTER) > 0);   // late-arriving results keep effective time
        o.setSource(c.source() == null ? ClinicalObservation.Source.MANUAL : c.source());
        o.setSourceDetail(c.sourceDetail());
        var u = CurrentUser.orNull();
        o.setRecordedBy(u == null ? new UUID(0, 0) : u.id());
        return observations.save(o);
    }

    private Escalation applyFlag(Flag f, ClinicalObservation obs, UUID facilityId, String key) {
        UUID episodeId = obs.getEpisodeId();
        if (episodeId == null) {
            episodeId = episodes.findByPatientIdOrderByCreatedAtDesc(obs.getPatientId()).stream()
                    .filter(e -> e.getStatus() == PregnancyEpisode.Status.ACTIVE || e.getStatus() == PregnancyEpisode.Status.DELIVERED)
                    .map(PregnancyEpisode::getId).findFirst().orElse(null);
        }
        if (f.riskFlag() != null && episodeId != null) {
            episodes.findById(episodeId).ifPresent(ep -> ep.getRiskFlags().add(f.riskFlag()));
        }
        String reason = f.reason() + (obs.isLateArrival() ? " [late-arriving result, effective " + obs.getEffectiveAt() + "]" : "");
        return escalations.raise(new EscalationService.Cmd(obs.getPatientId(), episodeId, facilityId, Escalation.SourceType.OBSERVATION,
                obs.getId(), f.severity(), reason, key));
    }

    private static void copyContext(ClinicalObservation from, ClinicalObservation to) {
        to.setPatientId(from.getPatientId());
        to.setEpisodeId(from.getEpisodeId());
        to.setEncounterId(from.getEncounterId());
        to.setCategory(from.getCategory());
        to.setCode(from.getCode());
        to.setValueUnit(from.getValueUnit());
        to.setEffectiveAt(from.getEffectiveAt());
        to.setIssuedAt(Instant.now());
        to.setLateArrival(false);
    }

    private static String summary(ClinicalObservation o) {
        return o.getCode().code() + "=" + (o.getValueNumeric() != null ? o.getValueNumeric().stripTrailingZeros().toPlainString() + " " + o.getValueUnit() : o.getValueText());
    }
}
