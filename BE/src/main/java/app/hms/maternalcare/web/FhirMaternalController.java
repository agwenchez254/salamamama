package app.hms.maternalcare.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.audit.Audited;
import app.hms.maternalcare.internal.fhir.MaternalFhirMapper;
import app.hms.maternalcare.internal.service.EpisodeService;
import app.hms.maternalcare.internal.service.ObservationService;
import app.hms.maternalcare.internal.service.PostpartumService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only FHIR R4 facade over the maternal aggregates (Observation, Condition, Immunization, CarePlan). */
@RestController
@RequiresFeature(Feature.MATERNAL_SALAMAMAMA)
@RequestMapping(value = "/fhir", produces = "application/fhir+json")
@PreAuthorize("hasAnyRole('OB_GYN','MIDWIFE','NURSE','PATIENT_MOTHER')")
class FhirMaternalController {
    private final ObservationService observations;
    private final EpisodeService episodes;
    private final PostpartumService postpartum;

    FhirMaternalController(ObservationService observations, EpisodeService episodes, PostpartumService postpartum) {
        this.observations = observations; this.episodes = episodes; this.postpartum = postpartum;
    }

    @GetMapping("/Observation/{id}")
    @Audited(action = "READ", resource = "Observation")
    Map<String, Object> observation(@PathVariable UUID id) { return MaternalFhirMapper.observation(observations.get(id)); }

    @GetMapping("/Observation")
    @Audited(action = "READ", resource = "Observation")
    Map<String, Object> observations(@RequestParam("patient") UUID patientId) {
        return MaternalFhirMapper.bundle(observations.forPatient(patientId).stream().map(MaternalFhirMapper::observation).toList());
    }

    @GetMapping("/Condition")
    @Audited(action = "READ", resource = "Condition")
    Map<String, Object> conditions(@RequestParam("patient") UUID patientId) {
        List<Map<String, Object>> all = new ArrayList<>();
        episodes.forPatient(patientId).forEach(ep -> all.addAll(MaternalFhirMapper.conditions(ep)));
        return MaternalFhirMapper.bundle(all);
    }

    @GetMapping("/Immunization")
    @Audited(action = "READ", resource = "Immunization")
    Map<String, Object> immunizations(@RequestParam("patient") UUID patientId) {
        return MaternalFhirMapper.bundle(postpartum.immunizationsFor(patientId).stream().map(v -> MaternalFhirMapper.immunization(v.record())).toList());
    }

    @GetMapping("/CarePlan")
    @Audited(action = "READ", resource = "CarePlan")
    Map<String, Object> carePlans(@RequestParam("patient") UUID patientId) {
        return MaternalFhirMapper.bundle(episodes.forPatient(patientId).stream()
                .map(ep -> MaternalFhirMapper.carePlan(ep, episodes.ancVisits(ep.getId()), postpartum.forEpisode(ep.getId()))).toList());
    }
}
