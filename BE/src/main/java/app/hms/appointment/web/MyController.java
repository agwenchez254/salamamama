package app.hms.appointment.web;

import app.hms.appointment.internal.Appointment;
import app.hms.appointment.internal.ClinicianViewService;
import app.hms.appointment.internal.MyAppointmentService;
import app.hms.audit.Audited;
import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.shared.web.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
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

/** "My" views: a patient's own appointments, and a clinician's own patients and schedule. */
@RestController
@RequiresFeature(Feature.CORE_HMS)
@RequestMapping("/api/v1/my")
class MyController {
    record BookRequest(@NotNull UUID practitionerId, @NotNull Instant start, Instant end, Appointment.Type type, @Size(max = 500) String reason) {}
    record MyAppointmentView(UUID id, UUID practitionerId, String practitionerName, String type, String status, Instant startAt, Instant endAt, String reason) {
        static MyAppointmentView of(MyAppointmentService.Row r) {
            var a = r.appointment();
            return new MyAppointmentView(a.getId(), a.getPractitionerId(), r.practitionerName(), a.getType().name(), a.getStatus().name(),
                    a.getStartAt(), a.getEndAt(), a.getReason());
        }
    }
    record NextView(UUID id, Instant startAt, Instant endAt, String type, String status) {
        static NextView of(Appointment a) { return a == null ? null : new NextView(a.getId(), a.getStartAt(), a.getEndAt(), a.getType().name(), a.getStatus().name()); }
    }
    record PatientView(UUID patientId, String patientName, Instant lastVisitAt, NextView nextAppointment, long visits) {
        static PatientView of(ClinicianViewService.PatientRow r) { return new PatientView(r.patientId(), r.patientName(), r.lastVisitAt(), NextView.of(r.next()), r.visits()); }
    }
    record ShiftWindow(Instant start, Instant end) {}
    record ScheduleAppointment(UUID id, UUID patientId, String patientName, String type, String status, Instant startAt, Instant endAt, String reason) {
        static ScheduleAppointment of(ClinicianViewService.ApptRow r) {
            var a = r.appointment();
            return new ScheduleAppointment(a.getId(), a.getPatientId(), r.patientName(), a.getType().name(), a.getStatus().name(), a.getStartAt(), a.getEndAt(), a.getReason());
        }
    }
    record ScheduleView(LocalDate date, List<ShiftWindow> shifts, List<ScheduleAppointment> appointments) {}

    private final MyAppointmentService mine;
    private final ClinicianViewService clinician;

    MyController(MyAppointmentService mine, ClinicianViewService clinician) { this.mine = mine; this.clinician = clinician; }

    @GetMapping("/appointments")
    @PreAuthorize("hasRole('PATIENT_MOTHER')")
    List<MyAppointmentView> myAppointments() { return mine.list().stream().map(MyAppointmentView::of).toList(); }

    @PostMapping("/appointments")
    @PreAuthorize("hasRole('PATIENT_MOTHER')")
    @ResponseStatus(HttpStatus.CREATED)
    @Audited(action = "CREATE", resource = "Appointment")
    MyAppointmentView book(@Valid @RequestBody BookRequest r) {
        return MyAppointmentView.of(mine.book(r.practitionerId(), r.start(), r.end(), r.type(), r.reason()));
    }

    @PostMapping("/appointments/{id}/cancel")
    @PreAuthorize("hasRole('PATIENT_MOTHER')")
    @Audited(action = "UPDATE", resource = "Appointment")
    MyAppointmentView cancel(@PathVariable UUID id) { return MyAppointmentView.of(mine.cancel(id)); }

    @GetMapping("/patients")
    @PreAuthorize("hasAnyRole('OB_GYN','MIDWIFE','NURSE')")
    List<PatientView> patients(@RequestParam(defaultValue = "upcoming") String scope, @RequestParam(required = false) String q) {
        ClinicianViewService.Scope s;
        try { s = ClinicianViewService.Scope.valueOf(scope.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw ApiException.badRequest("scope", "scope must be today, upcoming or attended"); }
        return clinician.patients(s, q).stream().map(PatientView::of).toList();
    }

    @GetMapping("/schedule")
    @PreAuthorize("hasAnyRole('OB_GYN','MIDWIFE','NURSE')")
    ScheduleView schedule(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        var s = clinician.schedule(date);
        return new ScheduleView(s.date(), s.shifts().stream().map(w -> new ShiftWindow(w.start(), w.end())).toList(),
                s.appointments().stream().map(ScheduleAppointment::of).toList());
    }
}
