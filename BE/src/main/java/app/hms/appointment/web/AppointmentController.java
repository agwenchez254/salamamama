package app.hms.appointment.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.appointment.internal.Appointment;
import app.hms.appointment.internal.AppointmentService;
import app.hms.audit.Audited;
import app.hms.shared.security.PatientScoped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiresFeature(Feature.CORE_HMS)
@RequestMapping("/api/v1/appointments")
@PreAuthorize("hasAnyRole('RECEPTIONIST','OB_GYN','MIDWIFE','NURSE')")
class AppointmentController {
    record BookRequest(@NotNull UUID patientId, @NotNull UUID practitionerId, @NotNull Appointment.Type type,
                       @NotNull Instant startAt, @NotNull Instant endAt, @Size(max = 500) String reason) implements PatientScoped {}
    record RescheduleRequest(@NotNull Instant startAt, @NotNull Instant endAt) {}
    record View(UUID id, UUID patientId, UUID practitionerId, String type, String status, Instant startAt, Instant endAt,
                String reason, long version) implements PatientScoped {
        static View of(Appointment a) {
            return new View(a.getId(), a.getPatientId(), a.getPractitionerId(), a.getType().name(), a.getStatus().name(),
                    a.getStartAt(), a.getEndAt(), a.getReason(), a.getVersion());
        }
    }

    private final AppointmentService service;

    AppointmentController(AppointmentService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Audited(action = "CREATE", resource = "Appointment")
    View book(@Valid @RequestBody BookRequest r) {
        return View.of(service.book(r.patientId(), r.practitionerId(), r.type(), r.startAt(), r.endAt(), r.reason()));
    }

    @PostMapping("/{id}/reschedule")
    @Audited(action = "UPDATE", resource = "Appointment")
    View reschedule(@PathVariable UUID id, @Valid @RequestBody RescheduleRequest r) { return View.of(service.reschedule(id, r.startAt(), r.endAt())); }

    @PostMapping("/{id}/check-in")
    @Audited(action = "UPDATE", resource = "Appointment")
    View checkIn(@PathVariable UUID id) { return View.of(service.transition(id, Appointment.Status.CHECKED_IN)); }

    @PostMapping("/{id}/complete")
    @Audited(action = "UPDATE", resource = "Appointment")
    View complete(@PathVariable UUID id) { return View.of(service.transition(id, Appointment.Status.COMPLETED)); }

    @PostMapping("/{id}/cancel")
    @Audited(action = "UPDATE", resource = "Appointment")
    View cancel(@PathVariable UUID id) { return View.of(service.transition(id, Appointment.Status.CANCELLED)); }

    @PostMapping("/{id}/no-show")
    @Audited(action = "UPDATE", resource = "Appointment")
    View noShow(@PathVariable UUID id) { return View.of(service.transition(id, Appointment.Status.NO_SHOW)); }

    @GetMapping
    List<View> list(@RequestParam Instant from, @RequestParam Instant to, @RequestParam(required = false) UUID practitionerId,
                    @RequestParam(required = false) UUID patientId) {
        return service.list(from, to, practitionerId, patientId).stream().map(View::of).toList();
    }
}
