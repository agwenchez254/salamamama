package app.hms.appointment.web;

import app.hms.appointment.internal.RosterService;
import app.hms.audit.Audited;
import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.shared.web.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Duty roster: who works when. Staff read it, administrators edit it, patients see who is on duty to choose a doctor. */
@RestController
@RequiresFeature(Feature.CORE_HMS)
@RequestMapping("/api/v1/roster")
class RosterController {
    private static final String STAFF = "hasAnyRole('ADMIN','RECEPTIONIST','OB_GYN','MIDWIFE','NURSE')";
    private static final String STAFF_AND_PATIENT = "hasAnyRole('ADMIN','RECEPTIONIST','OB_GYN','MIDWIFE','NURSE','PATIENT_MOTHER')";
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    record ShiftRequest(@NotNull UUID userId, @NotNull Integer dayOfWeek, @NotBlank String startTime, @NotBlank String endTime) {}
    record OffRequest(@NotNull UUID userId, @NotNull LocalDate offDate, @Size(max = 300) String reason) {}
    record ShiftView(UUID id, UUID userId, String fullName, String role, int dayOfWeek, String startTime, String endTime) {
        static ShiftView of(RosterService.ShiftRow r) {
            var s = r.shift();
            return new ShiftView(s.getId(), s.getUserId(), r.staff() == null ? null : r.staff().fullName(),
                    r.staff() == null || r.staff().role() == null ? null : r.staff().role().name(),
                    s.getDayOfWeek(), s.startTime().format(HHMM), s.endTime().format(HHMM));
        }
    }
    record OffView(UUID id, UUID userId, String fullName, LocalDate offDate, String reason) {
        static OffView of(RosterService.OffRow r) {
            var o = r.off();
            return new OffView(o.getId(), o.getUserId(), r.staff() == null ? null : r.staff().fullName(), o.getOffDate(), o.getReason());
        }
    }
    record WindowView(Instant start, Instant end) {
        static WindowView of(RosterService.Window w) { return new WindowView(w.start(), w.end()); }
    }
    record OnDutyView(UUID userId, String fullName, String role, List<WindowView> windows) {
        static OnDutyView of(RosterService.OnDuty d) {
            return new OnDutyView(d.staff().id(), d.staff().fullName(), d.staff().role().name(), d.windows().stream().map(WindowView::of).toList());
        }
    }

    private final RosterService roster;

    RosterController(RosterService roster) { this.roster = roster; }

    @GetMapping("/shifts")
    @PreAuthorize(STAFF)
    List<ShiftView> shifts(@RequestParam(required = false) UUID userId) { return roster.shifts(userId).stream().map(ShiftView::of).toList(); }

    @PostMapping("/shifts")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Audited(action = "CREATE", resource = "DutyShift")
    ShiftView addShift(@Valid @RequestBody ShiftRequest r) {
        return ShiftView.of(roster.addShift(r.userId(), r.dayOfWeek(), time(r.startTime()), time(r.endTime())));
    }

    @DeleteMapping("/shifts/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Audited(action = "DELETE", resource = "DutyShift")
    void deleteShift(@PathVariable UUID id) { roster.deleteShift(id); }

    @GetMapping("/off-days")
    @PreAuthorize(STAFF)
    List<OffView> offDays(@RequestParam(required = false) UUID userId,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return roster.offDays(userId, from, to).stream().map(OffView::of).toList();
    }

    @PostMapping("/off-days")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Audited(action = "CREATE", resource = "DutyOff")
    OffView addOffDay(@Valid @RequestBody OffRequest r) { return OffView.of(roster.addOffDay(r.userId(), r.offDate(), r.reason())); }

    @DeleteMapping("/off-days/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Audited(action = "DELETE", resource = "DutyOff")
    void deleteOffDay(@PathVariable UUID id) { roster.deleteOffDay(id); }

    @GetMapping("/on-duty")
    @PreAuthorize(STAFF_AND_PATIENT)
    List<OnDutyView> onDuty(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return roster.onDuty(date).stream().map(OnDutyView::of).toList();
    }

    @GetMapping("/slots")
    @PreAuthorize(STAFF_AND_PATIENT)
    List<WindowView> slots(@RequestParam UUID practitionerId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                           @RequestParam(defaultValue = "30") int minutes) {
        return roster.freeSlots(practitionerId, date, minutes).stream().map(WindowView::of).toList();
    }

    private static LocalTime time(String s) {
        try { return LocalTime.parse(s.trim()); }
        catch (DateTimeParseException e) { throw ApiException.badRequest("time", "Use HH:mm, for example 08:30"); }
    }
}
