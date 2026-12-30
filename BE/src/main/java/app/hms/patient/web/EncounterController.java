package app.hms.patient.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.audit.Audited;
import app.hms.patient.internal.Bed;
import app.hms.patient.internal.Encounter;
import app.hms.patient.internal.EncounterRepository.QueueRow;
import app.hms.patient.internal.EncounterService;
import app.hms.patient.internal.Ward;
import app.hms.shared.security.PatientScoped;
import app.hms.shared.web.ApiException;
import app.hms.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiresFeature(Feature.CORE_HMS)
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('RECEPTIONIST','OB_GYN','MIDWIFE','NURSE')")
class EncounterController {
    record OpenRequest(@NotNull UUID patientId, @NotNull Encounter.EncounterClass encounterClass, UUID wardId,
                       @Min(1) @Max(5) Short priority, @Size(max = 500) String chiefComplaint) {}
    record TriageRequest(@Min(1) @Max(5) short priority) {}
    record AdmitRequest(@NotNull UUID wardId, @NotNull UUID bedId) {}
    record EncounterView(UUID id, UUID patientId, String encounterClass, String status, UUID wardId, UUID bedId, short priority,
                         Instant startedAt, Instant endedAt, long version) implements PatientScoped {
        static EncounterView of(Encounter e) {
            return new EncounterView(e.getId(), e.getPatientId(), e.getEncounterClass().name(), e.getStatus().name(), e.getWardId(),
                    e.getBedId(), e.getPriority(), e.getStartedAt(), e.getEndedAt(), e.getVersion());
        }
    }
    record QueueItem(UUID encounterId, UUID patientId, String mrn, String patientName, short priority, String status, Instant startedAt,
                     long waitMinutes, UUID wardId, String chiefComplaint) {
        static QueueItem of(QueueRow r) {
            return new QueueItem(r.encounterId(), r.patientId(), r.mrn(), r.givenName() + " " + r.familyName(), r.priority(), r.status().name(),
                    r.startedAt(), Duration.between(r.startedAt(), Instant.now()).toMinutes(), r.wardId(), r.chiefComplaint());
        }
    }
    record WardView(UUID id, String code, String name, String type) {}
    record BedView(UUID id, String label) {}

    /** Whitelist: client sort keys → entity/projection paths (prevents sort-injection). */
    private static final Map<String, String> SORTS = Map.of("priority", "e.priority", "startedAt", "e.startedAt",
            "status", "e.status", "patientName", "p.familyName", "mrn", "p.mrn");

    private final EncounterService service;

    EncounterController(EncounterService service) { this.service = service; }

    @PostMapping("/encounters")
    @ResponseStatus(HttpStatus.CREATED)
    @Audited(action = "CREATE", resource = "Encounter")
    EncounterView open(@Valid @RequestBody OpenRequest r) {
        return EncounterView.of(service.open(r.patientId(), r.encounterClass(), r.wardId(), r.priority() == null ? 3 : r.priority(), r.chiefComplaint()));
    }

    @PostMapping("/encounters/{id}/triage")
    @PreAuthorize("hasAnyRole('OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "UPDATE", resource = "Encounter")
    EncounterView triage(@PathVariable UUID id, @Valid @RequestBody TriageRequest r) { return EncounterView.of(service.triage(id, r.priority())); }

    @PostMapping("/encounters/{id}/start")
    @PreAuthorize("hasAnyRole('OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "UPDATE", resource = "Encounter")
    EncounterView start(@PathVariable UUID id) { return EncounterView.of(service.start(id)); }

    @PostMapping("/encounters/{id}/admit")
    @PreAuthorize("hasAnyRole('OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "UPDATE", resource = "Encounter")
    EncounterView admit(@PathVariable UUID id, @Valid @RequestBody AdmitRequest r) { return EncounterView.of(service.admit(id, r.wardId(), r.bedId())); }

    @PostMapping("/encounters/{id}/close")
    @PreAuthorize("hasAnyRole('OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "UPDATE", resource = "Encounter")
    EncounterView close(@PathVariable UUID id) { return EncounterView.of(service.close(id)); }

    /** Server-driven ward queue: sort=priority,asc|startedAt,desc|patientName,asc ... page is 0-based. */
    @GetMapping("/encounters/queue")
    PageResponse<QueueItem> queue(@RequestParam(required = false) UUID wardId,
                                  @RequestParam(required = false) Set<Encounter.Status> status,
                                  @RequestParam(defaultValue = "priority,asc") String sort,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        String[] parts = sort.split(",");
        String path = SORTS.get(parts[0]);
        if (path == null) throw ApiException.badRequest("bad-sort", "Unsupported sort key; use one of " + SORTS.keySet());
        var dir = parts.length > 1 && parts[1].equalsIgnoreCase("desc") ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort s = JpaSort.unsafe(dir, path);
        if (!path.equals("e.startedAt")) s = s.and(JpaSort.unsafe(Sort.Direction.ASC, "e.startedAt")); // stable tie-break
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), s);
        var result = service.queue(wardId, status, pageable);
        return new PageResponse<>(result.getContent().stream().map(QueueItem::of).toList(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), parts[0] + "," + dir.name().toLowerCase());
    }

    @GetMapping("/wards")
    List<WardView> wards() { return service.wards().stream().map((Ward w) -> new WardView(w.getId(), w.getCode(), w.getName(), w.getType())).toList(); }

    @GetMapping("/wards/{wardId}/free-beds")
    List<BedView> freeBeds(@PathVariable UUID wardId) { return service.freeBeds(wardId).stream().map((Bed b) -> new BedView(b.getId(), b.getLabel())).toList(); }
}
