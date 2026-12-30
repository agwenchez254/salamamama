package app.hms.maternalcare.internal.service;

import app.hms.maternalcare.internal.domain.NewbornImmunizations;
import app.hms.maternalcare.internal.domain.PostpartumType;
import app.hms.maternalcare.internal.domain.Severity;
import app.hms.maternalcare.internal.model.Delivery;
import app.hms.maternalcare.internal.model.Escalation;
import app.hms.maternalcare.internal.model.ImmunizationRecord;
import app.hms.maternalcare.internal.model.Newborn;
import app.hms.maternalcare.internal.model.PostpartumVisit;
import app.hms.maternalcare.internal.model.PregnancyEpisode;
import app.hms.maternalcare.internal.model.Referral;
import app.hms.maternalcare.internal.model.Repositories;
import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryService {
    public record NewbornCmd(String sex, Short apgar1, Short apgar5, Integer birthWeightG, Short gestationalWeeks,
                             boolean nicuHandoff, String nicuReason, String birthRegistrationNo) {}
    public record DeliveryCmd(Instant deliveredAt, String mode, String outcome, Integer bloodLossMl, String complications, List<NewbornCmd> newborns) {}
    public record Recorded(Delivery delivery, List<Newborn> newborns, List<PostpartumVisit> visits) {}

    private final Repositories.Episodes episodes;
    private final Repositories.Deliveries deliveries;
    private final Repositories.Newborns newborns;
    private final Repositories.PostpartumVisits visits;
    private final Repositories.Immunizations immunizations;
    private final EscalationService escalations;
    private final PatientAccess patients;

    DeliveryService(Repositories.Episodes episodes, Repositories.Deliveries deliveries, Repositories.Newborns newborns,
                    Repositories.PostpartumVisits visits, Repositories.Immunizations immunizations, EscalationService escalations,
                    PatientAccess patients) {
        this.episodes = episodes; this.deliveries = deliveries; this.newborns = newborns; this.visits = visits;
        this.immunizations = immunizations; this.escalations = escalations; this.patients = patients;
    }

    @Transactional
    public Recorded record(UUID episodeId, DeliveryCmd c) {
        var ep = episodes.findById(episodeId).orElseThrow(() -> ApiException.notFound("Episode", episodeId));
        var mother = patients.requireAccessible(ep.getPatientId(), AccessScope.CLINICAL);
        if (ep.getStatus() != PregnancyEpisode.Status.ACTIVE) throw ApiException.conflict("bad-state", "Delivery can only be recorded for an active episode");
        if (deliveries.findByEpisodeId(episodeId).isPresent()) throw ApiException.conflict("duplicate-delivery", "A delivery is already recorded for this episode");
        Instant now = Instant.now();
        if (c.deliveredAt().isAfter(now.plusSeconds(300))) throw ApiException.unprocessable("delivered-at", "Delivery time cannot be in the future");
        boolean live = "LIVE_BIRTH".equals(c.outcome());
        if (live && (c.newborns() == null || c.newborns().isEmpty())) throw ApiException.unprocessable("newborn-required", "A live birth needs at least one newborn record");

        var d = new Delivery();
        d.setId(UUID.randomUUID());
        d.setEpisodeId(episodeId);
        d.setPatientId(ep.getPatientId());
        d.setFacilityId(mother.facilityId());
        d.setDeliveredAt(c.deliveredAt());
        d.setMode(c.mode());
        d.setOutcome(c.outcome());
        d.setBloodLossMl(c.bloodLossMl());
        d.setComplications(c.complications());
        d.setAttendedBy(CurrentUser.require().id());
        deliveries.save(d);

        LocalDate birthDate = c.deliveredAt().atZone(ZoneOffset.UTC).toLocalDate();
        List<Newborn> babies = new ArrayList<>();
        if (c.newborns() != null) {
            for (var n : c.newborns()) {
                var nb = new Newborn();
                nb.setId(UUID.randomUUID());
                nb.setDeliveryId(d.getId());
                nb.setSex(n.sex());
                nb.setApgar1(n.apgar1());
                nb.setApgar5(n.apgar5());
                nb.setBirthWeightG(n.birthWeightG());
                nb.setGestationalWeeks(n.gestationalWeeks());
                nb.setNicuHandoff(n.nicuHandoff());
                nb.setNicuReason(n.nicuReason());
                nb.setBirthRegistrationNo(n.birthRegistrationNo());
                if (n.birthRegistrationNo() != null) nb.setBirthRegisteredAt(LocalDate.now(ZoneOffset.UTC));
                if (live) {
                    UUID babyId = patients.registerNewborn(ep.getPatientId(), n.sex(), birthDate);
                    nb.setPatientId(babyId);
                    for (var dose : NewbornImmunizations.starter(birthDate)) {
                        var im = new ImmunizationRecord();
                        im.setId(UUID.randomUUID());
                        im.setPatientId(babyId);
                        im.setVaccine(dose.vaccine());
                        im.setDoseNumber((short) dose.dose());
                        im.setDueDate(dose.due());
                        im.setOrigin("NEWBORN_STARTER");
                        immunizations.save(im);
                    }
                    if (n.nicuHandoff()) {
                        var esc = escalations.raise(new EscalationService.Cmd(babyId, episodeId, mother.facilityId(), Escalation.SourceType.OBSERVATION, nb.getId(),
                                Severity.URGENT, "NICU handoff: " + (n.nicuReason() == null ? "unspecified" : n.nicuReason()), "nicu-" + nb.getId()));
                        escalations.createReferral(babyId, episodeId, esc.getId(), Referral.Type.NICU, "NICU", n.nicuReason());
                    } else if (n.apgar5() != null && n.apgar5() < 7) {
                        escalations.raise(new EscalationService.Cmd(babyId, episodeId, mother.facilityId(), Escalation.SourceType.OBSERVATION, nb.getId(),
                                Severity.URGENT, "Low 5-minute APGAR (" + n.apgar5() + ")", "apgar-" + nb.getId()));
                    }
                }
                babies.add(newborns.save(nb));
            }
        }
        if (c.bloodLossMl() != null && c.bloodLossMl() >= 1000) {
            escalations.raise(new EscalationService.Cmd(ep.getPatientId(), episodeId, mother.facilityId(), Escalation.SourceType.OBSERVATION, d.getId(),
                    Severity.EMERGENT, "Estimated blood loss " + c.bloodLossMl() + " mL (possible PPH)", "pph-" + d.getId()));
        }

        List<PostpartumVisit> schedule = new ArrayList<>();
        for (PostpartumType t : PostpartumType.values()) {
            var v = new PostpartumVisit();
            v.setId(UUID.randomUUID());
            v.setEpisodeId(episodeId);
            v.setPatientId(ep.getPatientId());
            v.setFacilityId(mother.facilityId());
            v.setType(t);
            v.setDueAt(t.dueAt(c.deliveredAt()));
            v.setWindowEnd(t.windowEnd(c.deliveredAt()));
            schedule.add(visits.save(v));
        }
        ep.moveTo(PregnancyEpisode.Status.DELIVERED);
        return new Recorded(d, babies, schedule);
    }

    @Transactional(readOnly = true)
    public Recorded get(UUID episodeId) {
        var ep = episodes.findById(episodeId).orElseThrow(() -> ApiException.notFound("Episode", episodeId));
        patients.requireAccessible(ep.getPatientId(), AccessScope.CLINICAL);
        var d = deliveries.findByEpisodeId(episodeId).orElseThrow(() -> ApiException.notFound("Delivery for episode", episodeId));
        return new Recorded(d, newborns.findByDeliveryId(d.getId()), visits.findByEpisodeIdOrderByDueAt(episodeId));
    }
}
