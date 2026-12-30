package app.hms.maternalcare.internal.service;

import app.hms.maternalcare.internal.domain.EpdsScorer;
import app.hms.maternalcare.internal.domain.RedFlagEvaluator;
import app.hms.maternalcare.internal.domain.RiskFlag;
import app.hms.maternalcare.internal.model.ClinicalObservation;
import app.hms.maternalcare.internal.model.EpdsScreening;
import app.hms.maternalcare.internal.model.Escalation;
import app.hms.maternalcare.internal.model.PregnancyEpisode;
import app.hms.maternalcare.internal.model.Referral;
import app.hms.maternalcare.internal.model.Repositories;
import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.coding.CodeableConcept;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EpdsService {
    public record Outcome(EpdsScreening screening, Escalation escalation, Referral referral) {}

    private final Repositories.Epds epds;
    private final Repositories.Episodes episodes;
    private final EscalationService escalations;
    private final ObservationService observations;
    private final PatientAccess patients;
    private final int threshold;
    private final int highThreshold;

    EpdsService(Repositories.Epds epds, Repositories.Episodes episodes, EscalationService escalations, ObservationService observations,
                PatientAccess patients, @Value("${hms.maternal.epds-threshold}") int threshold,
                @Value("${hms.maternal.epds-urgent-threshold}") int highThreshold) {
        this.epds = epds; this.episodes = episodes; this.escalations = escalations; this.observations = observations;
        this.patients = patients; this.threshold = threshold; this.highThreshold = highThreshold;
    }

    @Transactional
    public Outcome screen(UUID episodeId, short[] answers) {
        var ep = episodes.findById(episodeId).orElseThrow(() -> ApiException.notFound("Episode", episodeId));
        var p = patients.requireAccessible(ep.getPatientId(), AccessScope.CLINICAL);
        if (ep.getStatus() == PregnancyEpisode.Status.TERMINATED) {
            throw ApiException.conflict("bad-state", "Episode does not accept screening");
        }
        var phase = ep.getStatus() == PregnancyEpisode.Status.ACTIVE ? EpdsScreening.Phase.ANTENATAL : EpdsScreening.Phase.POSTNATAL;
        var result = EpdsScorer.score(answers, threshold, highThreshold);
        Instant now = Instant.now();

        var s = new EpdsScreening();
        s.setId(UUID.randomUUID());
        s.setPatientId(ep.getPatientId());
        s.setEpisodeId(episodeId);
        s.setPhase(phase);
        s.setAdministeredAt(now);
        s.setAdministeredBy(CurrentUser.require().id());
        s.setAnswers(answers);
        s.setTotalScore((short) result.total());
        s.setSelfHarmFlag(result.selfHarm());
        s.setRiskLevel(result.risk());

        // LOINC 71354-5 total score kept as a coded Observation so it exports to FHIR and trends with other vitals.
        observations.recordInternal(new ObservationService.Cmd(ep.getPatientId(), episodeId, null, "survey",
                CodeableConcept.loinc(RedFlagEvaluator.LOINC_EPDS, "Edinburgh Postnatal Depression Scale [EPDS]"),
                BigDecimal.valueOf(result.total()), "{score}", null, now, ClinicalObservation.Source.MANUAL, "epds-" + phase), p.facilityId());

        Escalation esc = null;
        Referral ref = null;
        if (result.needsEscalation()) {
            String why = result.selfHarm()
                    ? "EPDS item 10 positive (thoughts of self-harm); total " + result.total() + " — same-day clinician review"
                    : "EPDS total " + result.total() + " at or above threshold (" + (result.total() >= highThreshold ? highThreshold : threshold) + ")";
            esc = escalations.raise(new EscalationService.Cmd(ep.getPatientId(), episodeId, p.facilityId(), Escalation.SourceType.EPDS,
                    s.getId(), result.severity(), why, "epds-" + s.getId()));
            s.setEscalationId(esc.getId());
            ep.getRiskFlags().add(RiskFlag.POSTNATAL_DEPRESSION_RISK);
            if (result.needsReferral()) {
                ref = escalations.createReferral(ep.getPatientId(), episodeId, esc.getId(), Referral.Type.MENTAL_HEALTH, "Mental health service", why);
            }
        }
        epds.save(s);
        return new Outcome(s, esc, ref);
    }

    @Transactional(readOnly = true)
    public List<EpdsScreening> history(UUID episodeId) {
        var ep = episodes.findById(episodeId).orElseThrow(() -> ApiException.notFound("Episode", episodeId));
        patients.requireAccessible(ep.getPatientId(), AccessScope.CLINICAL);
        return epds.findByEpisodeIdOrderByAdministeredAtDesc(episodeId);
    }
}
