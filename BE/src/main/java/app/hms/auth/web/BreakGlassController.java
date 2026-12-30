package app.hms.auth.web;

import app.hms.auth.internal.BreakGlassGrant;
import app.hms.auth.internal.BreakGlassService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/break-glass")
class BreakGlassController {
    record Request(@NotNull UUID patientId, @NotNull @Size(min = 20, max = 1000, message = "justification must be 20-1000 characters") String justification) {}
    record GrantView(UUID id, UUID userId, UUID patientId, String justification, Instant grantedAt, Instant expiresAt, Instant reviewedAt) {
        static GrantView of(BreakGlassGrant g) {
            return new GrantView(g.getId(), g.getUserId(), g.getPatientId(), g.getJustification(), g.getGrantedAt(), g.getExpiresAt(), g.getReviewedAt());
        }
    }

    private final BreakGlassService service;

    BreakGlassController(BreakGlassService service) { this.service = service; }

    @PostMapping
    @PreAuthorize("hasAnyRole('OB_GYN','MIDWIFE','NURSE')")
    GrantView activate(@Valid @RequestBody Request r) { return GrantView.of(service.activate(r.patientId(), r.justification())); }

    @GetMapping("/pending-review")
    @PreAuthorize("hasRole('ADMIN')")
    List<GrantView> pending() { return service.pendingReview().stream().map(GrantView::of).toList(); }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasRole('ADMIN')")
    void review(@PathVariable UUID id) { service.review(id); }
}
