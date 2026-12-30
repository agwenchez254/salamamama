package app.hms.entitlements.web;

import app.hms.entitlements.EntitlementService;
import app.hms.entitlements.Feature;
import app.hms.entitlements.internal.Subscription;
import app.hms.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/entitlements")
class EntitlementController {
    record MyEntitlements(UUID facilityId, Set<Feature> features) {}
    record SubscriptionView(Feature feature, String status, Instant startsAt, Instant endsAt) {
        static SubscriptionView of(Subscription s) { return new SubscriptionView(Feature.valueOf(s.getFeature()), s.getStatus(), s.getStartsAt(), s.getEndsAt()); }
    }
    record SetRequest(@NotNull Boolean active, Instant endsAt) {}

    private final EntitlementService service;

    EntitlementController(EntitlementService service) { this.service = service; }

    /** Drives UI navigation (hides modules); the server still enforces every call independently. */
    @GetMapping("/me")
    MyEntitlements mine() {
        var u = CurrentUser.require();
        return new MyEntitlements(u.facilityId(), service.enabledFor(u.facilityId()));
    }

    /** Platform console: all facilities and what each has subscribed to. */
    @GetMapping("/facilities")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    List<EntitlementService.FacilityOverview> overview() { return service.overview(); }

    @GetMapping("/facilities/{facilityId}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    List<SubscriptionView> of(@PathVariable UUID facilityId) { return service.subscriptionsOf(facilityId).stream().map(SubscriptionView::of).toList(); }

    /** Platform-level control, SUPER_ADMIN only (a facility's own ADMIN cannot buy or cancel add-ons). In production, front this with the vendor's subscription/billing control plane. */
    @PutMapping("/facilities/{facilityId}/{feature}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    SubscriptionView set(@PathVariable UUID facilityId, @PathVariable Feature feature, @Valid @RequestBody SetRequest r) {
        return SubscriptionView.of(service.set(facilityId, feature, r.active(), r.endsAt()));
    }
}
