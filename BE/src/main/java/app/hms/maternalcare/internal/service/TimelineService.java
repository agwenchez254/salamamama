package app.hms.maternalcare.internal.service;

import app.hms.maternalcare.internal.model.Repositories;
import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.web.ApiException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Merges every clinical event of a pregnancy episode into one reverse-chronological feed for the workspace UI. */
@Service
public class TimelineService {
    public record Item(String kind, Instant at, String title, String detail, String status, String severity, UUID refId) {}

    private final Repositories.Episodes episodes;
    private final Repositories.AncVisits anc;
    private final Repositories.Observations observations;
    private final Repositories.Epds epds;
    private final Repositories.Escalations escalations;
    private final Repositories.Deliveries deliveries;
    private final Repositories.PostpartumVisits postpartum;
    private final Repositories.Referrals referrals;
    private final PatientAccess patients;

    TimelineService(Repositories.Episodes episodes, Repositories.AncVisits anc, Repositories.Observations observations, Repositories.Epds epds,
                    Repositories.Escalations escalations, Repositories.Deliveries deliveries, Repositories.PostpartumVisits postpartum,
                    Repositories.Referrals referrals, PatientAccess patients) {
        this.episodes = episodes; this.anc = anc; this.observations = observations; this.epds = epds; this.escalations = escalations;
        this.deliveries = deliveries; this.postpartum = postpartum; this.referrals = referrals; this.patients = patients;
    }

    @Transactional(readOnly = true)
    public List<Item> timeline(UUID episodeId) {
        var ep = episodes.findById(episodeId).orElseThrow(() -> ApiException.notFound("Episode", episodeId));
        patients.requireAccessible(ep.getPatientId(), AccessScope.CLINICAL);
        List<Item> out = new ArrayList<>();
        out.add(new Item("EPISODE", ep.getCreatedAt(), "Pregnancy episode opened", "EDD " + ep.getEdd() + " (" + ep.getEddMethod() + "), G" + ep.getGravida() + "P" + ep.getParity(), ep.getStatus().name(), null, ep.getId()));
        anc.findByEpisodeIdOrderByVisitNumber(episodeId).forEach(v -> out.add(new Item("ANC_VISIT",
                v.getPerformedAt() != null ? v.getPerformedAt() : v.getScheduledDate().atTime(LocalTime.NOON).toInstant(ZoneOffset.UTC),
                "ANC contact " + v.getVisitNumber(), v.getNotes(), v.getStatus().name(), null, v.getId())));
        observations.findByEpisodeIdOrderByEffectiveAtDesc(episodeId).forEach(o -> out.add(new Item("OBSERVATION", o.getEffectiveAt(),
                o.getCode().display() == null ? o.getCode().code() : o.getCode().display(),
                (o.getValueNumeric() != null ? o.getValueNumeric().stripTrailingZeros().toPlainString() + " " + o.getValueUnit() : o.getValueText())
                        + (o.isLateArrival() ? " (late-arriving)" : "") + (o.getSupersedesId() != null ? " (correction)" : ""),
                o.getStatus().name(), null, o.getId())));
        epds.findByEpisodeIdOrderByAdministeredAtDesc(episodeId).forEach(e -> out.add(new Item("EPDS", e.getAdministeredAt(),
                "EPDS screening (" + e.getPhase().name().toLowerCase() + ")", "Score " + e.getTotalScore() + (e.isSelfHarmFlag() ? " · item 10 positive" : ""),
                e.getRiskLevel().name(), e.getRiskLevel().name(), e.getId())));
        escalations.findByEpisodeIdOrderByRaisedAtDesc(episodeId).forEach(e -> out.add(new Item("ESCALATION", e.getRaisedAt(),
                "Escalation: " + e.getSourceType().name().toLowerCase().replace('_', ' '), e.getReason(), e.getStatus().name(), e.getSeverity().name(), e.getId())));
        referrals.findByEpisodeIdOrderByRequestedAtDesc(episodeId).forEach(r -> out.add(new Item("REFERRAL", r.getRequestedAt(),
                "Referral: " + r.getType().name().toLowerCase().replace('_', ' '), r.getDestination(), r.getStatus().name(), null, r.getId())));
        deliveries.findByEpisodeId(episodeId).ifPresent(d -> out.add(new Item("DELIVERY", d.getDeliveredAt(), "Delivery (" + d.getMode() + ")", d.getOutcome(), "FINAL", null, d.getId())));
        postpartum.findByEpisodeIdOrderByDueAt(episodeId).forEach(v -> out.add(new Item("POSTPARTUM_VISIT",
                v.getCompletedAt() != null ? v.getCompletedAt() : v.getDueAt(), "Postpartum check " + v.getType(), v.getNotes(), v.getStatus().name(), null, v.getId())));
        out.sort(Comparator.comparing(Item::at).reversed());
        return out;
    }
}
