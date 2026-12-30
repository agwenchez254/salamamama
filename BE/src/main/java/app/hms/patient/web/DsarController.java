package app.hms.patient.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.audit.Audited;
import app.hms.patient.internal.DsarRequest;
import app.hms.patient.internal.PatientService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Kenya DPA 2019 data-subject requests: access, rectification, restriction, objection, erasure review. */
@RestController
@RequiresFeature(Feature.CORE_HMS)
@RequestMapping("/api/v1")
class DsarController {
    record OpenRequest(@NotBlank @Pattern(regexp = "ACCESS|RECTIFICATION|RESTRICTION|OBJECTION|ERASURE_REVIEW") String type,
                       @Size(max = 2000) String details) {}
    record CompleteRequest(@NotBlank @Size(max = 2000) String outcomeNote) {}
    record DsarView(UUID id, UUID patientId, String type, String status, Instant requestedAt, Instant dueAt, Instant completedAt) {
        static DsarView of(DsarRequest d) { return new DsarView(d.getId(), d.getPatientId(), d.getType(), d.getStatus(), d.getRequestedAt(), d.getDueAt(), d.getCompletedAt()); }
    }

    private final PatientService service;

    DsarController(PatientService service) { this.service = service; }

    @PostMapping("/patients/{patientId}/dsar")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('RECEPTIONIST','OB_GYN','MIDWIFE','NURSE','PATIENT_MOTHER')")
    @Audited(action = "DSAR_OPEN", resource = "Patient")
    DsarView open(@PathVariable UUID patientId, @Valid @RequestBody OpenRequest r) {
        return DsarView.of(service.openDsar(patientId, r.type(), r.details()));
    }

    @GetMapping("/dsar")
    @PreAuthorize("hasRole('ADMIN')")
    List<DsarView> open() { return service.openDsars().stream().map(DsarView::of).toList(); }

    @PostMapping("/dsar/{id}/complete")
    @PreAuthorize("hasRole('ADMIN')")
    DsarView complete(@PathVariable UUID id, @Valid @RequestBody CompleteRequest r) { return DsarView.of(service.completeDsar(id, r.outcomeNote())); }
}
