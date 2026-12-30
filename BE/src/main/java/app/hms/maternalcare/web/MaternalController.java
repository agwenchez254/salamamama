package app.hms.maternalcare.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import static app.hms.maternalcare.web.MaternalDtos.*;

import app.hms.audit.Audited;
import app.hms.maternalcare.internal.domain.EddCalculator;
import app.hms.maternalcare.internal.domain.Severity;
import app.hms.maternalcare.internal.model.Escalation;
import app.hms.maternalcare.internal.service.DeliveryService;
import app.hms.maternalcare.internal.service.EpdsService;
import app.hms.maternalcare.internal.service.EpisodeService;
import app.hms.maternalcare.internal.service.EscalationService;
import app.hms.maternalcare.internal.service.ObservationService;
import app.hms.maternalcare.internal.service.PostpartumService;
import app.hms.maternalcare.internal.service.TimelineService;
import app.hms.shared.web.ApiException;
import app.hms.shared.web.PageResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Maternal care REST API. Clinical content is decision support only: rules raise escalations for clinician review.
 * PATIENT_MOTHER may read her own chart (enforced by the patient access policy); writes need a clinical role.
 */
@RestController
@RequiresFeature(Feature.MATERNAL_SALAMAMAMA)
@RequestMapping("/api/v1/maternal")
class MaternalController {
    private static final String CLINICIAN = "hasAnyRole('OB_GYN','MIDWIFE','NURSE')";
    private static final String CLINICIAN_OR_MOTHER = "hasAnyRole('OB_GYN','MIDWIFE','NURSE','PATIENT_MOTHER')";
    /** Whitelisted escalation sort keys → entity properties. */
    private static final Map<String, String> ESC_SORTS = Map.of("severity", "severityRank", "raisedAt", "raisedAt", "status", "status");

    private final EpisodeService episodes;
    private final ObservationService observations;
    private final EscalationService escalations;
    private final EpdsService epds;
    private final DeliveryService deliveries;
    private final PostpartumService postpartum;
    private final TimelineService timeline;

    MaternalController(EpisodeService episodes, ObservationService observations, EscalationService escalations, EpdsService epds,
                       DeliveryService deliveries, PostpartumService postpartum, TimelineService timeline) {
        this.episodes = episodes; this.observations = observations; this.escalations = escalations; this.epds = epds;
        this.deliveries = deliveries; this.postpartum = postpartum; this.timeline = timeline;
    }

    private static EpisodeView view(app.hms.maternalcare.internal.model.PregnancyEpisode e) {
        return EpisodeView.of(e, EddCalculator.gestationalDays(e.getEdd(), LocalDate.now(ZoneOffset.UTC)));
    }

    // ===== episodes & ANC =====

    @PostMapping("/episodes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLINICIAN)
    @Audited(action = "CREATE", resource = "PregnancyEpisode")
    EpisodeView open(@Valid @RequestBody OpenEpisodeRequest r) {
        return view(episodes.open(new EpisodeService.OpenCmd(r.patientId(), r.lmp(), r.ultrasoundEdd(), r.gravida(), r.parity(), r.abortions(), r.riskFlags())));
    }

    @GetMapping("/patients/{patientId}/episodes")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    @Audited(action = "READ", resource = "PregnancyEpisode")
    List<EpisodeView> episodesOf(@PathVariable UUID patientId) { return episodes.forPatient(patientId).stream().map(MaternalController::view).toList(); }

    @GetMapping("/episodes/{id}")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    @Audited(action = "READ", resource = "PregnancyEpisode")
    EpisodeView episode(@PathVariable UUID id) { return view(episodes.get(id)); }

    @PostMapping("/episodes/{id}/risk-flags")
    @PreAuthorize(CLINICIAN)
    @Audited(action = "UPDATE", resource = "PregnancyEpisode")
    EpisodeView addRisk(@PathVariable UUID id, @Valid @RequestBody RiskFlagRequest r) { return view(episodes.addRiskFlag(id, r.flag())); }

    @GetMapping("/episodes/{id}/anc-visits")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    List<AncVisitView> anc(@PathVariable UUID id) { return episodes.ancVisits(id).stream().map(AncVisitView::of).toList(); }

    @PostMapping("/episodes/{id}/anc-visits/{visitId}/complete")
    @PreAuthorize(CLINICIAN)
    @Audited(action = "UPDATE", resource = "AncVisit", idParam = "visitId")
    AncVisitView completeAnc(@PathVariable UUID id, @PathVariable UUID visitId, @Valid @RequestBody CompleteAncRequest r) {
        return AncVisitView.of(episodes.completeAnc(id, visitId, new EpisodeService.AncCmd(r.fundalHeightCm(), r.fetalHeartRate(), r.fetalMovement(),
                r.presentation(), r.notes(), r.systolic(), r.diastolic())));
    }

    @GetMapping("/episodes/{id}/timeline")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    @Audited(action = "READ", resource = "PregnancyEpisodeTimeline")
    List<TimelineService.Item> timeline(@PathVariable UUID id) { return timeline.timeline(id); }

    // ===== observations =====

    @PostMapping("/patients/{patientId}/observations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLINICIAN)
    @Audited(action = "CREATE", resource = "Observation")
    RecordedView record(@PathVariable UUID patientId, @Valid @RequestBody ObservationRequest r) {
        var rec = observations.record(new ObservationService.Cmd(patientId, r.episodeId(), r.encounterId(), r.category(), r.code().toConcept(), r.value(),
                r.unit(), r.text(), r.effectiveAt(), r.source(), r.sourceDetail()));
        return recorded(rec);
    }

    @PostMapping("/patients/{patientId}/observations/blood-pressure")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLINICIAN)
    @Audited(action = "CREATE", resource = "Observation")
    RecordedView bloodPressure(@PathVariable UUID patientId, @Valid @RequestBody BloodPressureRequest r) {
        return recorded(observations.recordBloodPressure(patientId, r.episodeId(), r.encounterId(), r.systolic(), r.diastolic(), r.effectiveAt(),
                r.source(), r.sourceDetail(), null));
    }

    @GetMapping("/patients/{patientId}/observations")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    @Audited(action = "READ", resource = "Observation")
    List<ObservationView> observations(@PathVariable UUID patientId) { return observations.forPatient(patientId).stream().map(ObservationView::of).toList(); }

    /** Addendum: supersedes the original (kept, flagged AMENDED). Mandatory reason; audited with before/after. */
    @PostMapping("/observations/{id}/correct")
    @PreAuthorize(CLINICIAN)
    RecordedView correct(@PathVariable UUID id, @Valid @RequestBody CorrectionRequest r) { return recorded(observations.correct(id, r.value(), r.text(), r.reason())); }

    @PostMapping("/observations/{id}/entered-in-error")
    @PreAuthorize(CLINICIAN)
    ObservationView enteredInError(@PathVariable UUID id, @Valid @RequestBody ResolveRequest r) { return ObservationView.of(observations.markEnteredInError(id, r.note())); }

    private static RecordedView recorded(ObservationService.Recorded rec) {
        return new RecordedView(rec.observations().stream().map(ObservationView::of).toList(), rec.escalations().stream().map(EscalationView::of).toList());
    }

    // ===== escalations & referrals =====

    /** Server-driven escalation queue: sort=severity,asc (EMERGENT first) | raisedAt,desc | status,asc. */
    @GetMapping("/escalations")
    @PreAuthorize(CLINICIAN)
    PageResponse<EscalationView> queue(@RequestParam(required = false) Set<Escalation.Status> status, @RequestParam(required = false) Severity minSeverity,
                                       @RequestParam(defaultValue = "severity,asc") String sort, @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        String[] parts = sort.split(",");
        String prop = ESC_SORTS.get(parts[0]);
        if (prop == null) throw ApiException.badRequest("bad-sort", "Unsupported sort key; use one of " + ESC_SORTS.keySet());
        var dir = parts.length > 1 && parts[1].equalsIgnoreCase("desc") ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort s = Sort.by(dir, prop);
        if (!prop.equals("raisedAt")) s = s.and(Sort.by(Sort.Direction.ASC, "raisedAt"));
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), s);
        var result = escalations.queue(status, minSeverity, pageable);
        return new PageResponse<>(result.getContent().stream().map(EscalationView::of).toList(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), parts[0] + "," + dir.name().toLowerCase());
    }

    /** Manual red-flag symptom escalation. The Idempotency-Key header makes client retries safe. */
    @PostMapping("/escalations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLINICIAN)
    @Audited(action = "CREATE", resource = "Escalation")
    EscalationView raise(@RequestHeader("Idempotency-Key") String idempotencyKey, @Valid @RequestBody SymptomRequest r) {
        if (idempotencyKey.isBlank() || idempotencyKey.length() > 70) throw ApiException.badRequest("idempotency-key", "Idempotency-Key must be 1-70 characters");
        return EscalationView.of(escalations.raiseSymptoms(r.patientId(), r.episodeId(), r.symptoms(), r.notes(), idempotencyKey));
    }

    @PostMapping("/escalations/{id}/acknowledge")
    @PreAuthorize(CLINICIAN)
    EscalationView acknowledge(@PathVariable UUID id) { return EscalationView.of(escalations.transition(id, Escalation.Status.ACKNOWLEDGED, null)); }

    @PostMapping("/escalations/{id}/start")
    @PreAuthorize(CLINICIAN)
    EscalationView startWork(@PathVariable UUID id) { return EscalationView.of(escalations.transition(id, Escalation.Status.IN_PROGRESS, null)); }

    @PostMapping("/escalations/{id}/resolve")
    @PreAuthorize(CLINICIAN)
    EscalationView resolve(@PathVariable UUID id, @Valid @RequestBody ResolveRequest r) { return EscalationView.of(escalations.transition(id, Escalation.Status.RESOLVED, r.note())); }

    @PostMapping("/referrals")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLINICIAN)
    @Audited(action = "CREATE", resource = "Referral")
    ReferralView refer(@Valid @RequestBody ReferralRequest r) {
        return ReferralView.of(escalations.refer(r.patientId(), r.episodeId(), r.escalationId(), r.type(), r.destination(), r.notes()));
    }

    @PostMapping("/referrals/{id}/status")
    @PreAuthorize(CLINICIAN)
    ReferralView referralStatus(@PathVariable UUID id, @Valid @RequestBody ReferralStatusRequest r) { return ReferralView.of(escalations.updateReferral(id, r.status(), r.scheduledFor())); }

    @GetMapping("/patients/{patientId}/referrals")
    @PreAuthorize(CLINICIAN)
    List<ReferralView> referrals(@PathVariable UUID patientId) { return escalations.referralsFor(patientId).stream().map(ReferralView::of).toList(); }

    // ===== EPDS =====

    @PostMapping("/episodes/{id}/epds")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLINICIAN)
    @Audited(action = "CREATE", resource = "EpdsScreening")
    EpdsView screen(@PathVariable UUID id, @Valid @RequestBody EpdsRequest r) {
        var o = epds.screen(id, r.toArray());
        return EpdsView.of(o.screening(), o.escalation(), o.referral());
    }

    @GetMapping("/episodes/{id}/epds")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    List<EpdsView> epdsHistory(@PathVariable UUID id) { return epds.history(id).stream().map(s -> EpdsView.of(s, null, null)).toList(); }

    // ===== delivery, newborn, postpartum =====

    @PostMapping("/episodes/{id}/delivery")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLINICIAN)
    @Audited(action = "CREATE", resource = "Delivery")
    DeliveryView deliver(@PathVariable UUID id, @Valid @RequestBody DeliveryRequest r) {
        var cmds = r.newborns() == null ? List.<DeliveryService.NewbornCmd>of() : r.newborns().stream().map(n -> new DeliveryService.NewbornCmd(n.sex(), n.apgar1(), n.apgar5(),
                n.birthWeightG(), n.gestationalWeeks(), n.nicuHandoff(), n.nicuReason(), n.birthRegistrationNo())).toList();
        var rec = deliveries.record(id, new DeliveryService.DeliveryCmd(r.deliveredAt(), r.mode(), r.outcome(), r.bloodLossMl(), r.complications(), cmds));
        return DeliveryView.of(rec.delivery(), rec.newborns(), rec.visits());
    }

    @GetMapping("/episodes/{id}/delivery")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    @Audited(action = "READ", resource = "Delivery")
    DeliveryView delivery(@PathVariable UUID id) {
        var rec = deliveries.get(id);
        return DeliveryView.of(rec.delivery(), rec.newborns(), rec.visits());
    }

    @GetMapping("/episodes/{id}/postpartum-visits")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    List<PostpartumVisitView> visits(@PathVariable UUID id) { return postpartum.forEpisode(id).stream().map(PostpartumVisitView::of).toList(); }

    @PostMapping("/postpartum-visits/{id}/complete")
    @PreAuthorize(CLINICIAN)
    @Audited(action = "UPDATE", resource = "PostpartumVisit")
    PostpartumVisitView completeVisit(@PathVariable UUID id, @Valid @RequestBody CompletePostpartumRequest r) {
        return PostpartumVisitView.of(postpartum.complete(id, new PostpartumService.CompleteCmd(r.systolic(), r.diastolic(), r.lochia(), r.woundStatus(),
                r.lactationNotes(), r.contraceptionCounselled(), r.contraceptionMethod(), r.notes())));
    }

    // ===== immunization =====

    @GetMapping("/patients/{patientId}/immunizations")
    @PreAuthorize(CLINICIAN_OR_MOTHER)
    @Audited(action = "READ", resource = "Immunization")
    List<ImmunizationView> immunizations(@PathVariable UUID patientId) {
        return postpartum.immunizationsFor(patientId).stream().map(v -> ImmunizationView.of(v.record(), v.overdue())).toList();
    }

    @PostMapping("/immunizations/{id}/administer")
    @PreAuthorize(CLINICIAN)
    ImmunizationView administer(@PathVariable UUID id, @Valid @RequestBody AdministerRequest r) {
        return ImmunizationView.of(postpartum.administer(id, r.lotNumber()), false);
    }
}
