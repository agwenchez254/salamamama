package app.hms.entitlements;

import app.hms.audit.AuditService;
import app.hms.entitlements.internal.Subscription;
import app.hms.entitlements.internal.SubscriptionRepository;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EntitlementService {
    private final SubscriptionRepository repo;
    private final AuditService audit;
    private final JdbcClient jdbc;

    EntitlementService(SubscriptionRepository repo, AuditService audit, JdbcClient jdbc) { this.repo = repo; this.audit = audit; this.jdbc = jdbc; }

    public record FacilityOverview(UUID id, String code, String name, Set<Feature> active, List<Subscription> subscriptions) {}

    /** Platform console: every facility with its subscriptions. Reads only facility id/code/name (read-only; the facility table belongs to the auth schema). */
    @Transactional(readOnly = true)
    public List<FacilityOverview> overview() {
        Instant now = Instant.now();
        return jdbc.sql("select id, code, name from facility order by code").query((rs, n) -> {
            UUID id = rs.getObject("id", UUID.class);
            var subs = repo.findByFacilityId(id);
            Set<Feature> active = EnumSet.noneOf(Feature.class);
            subs.stream().filter(s -> s.isActiveAt(now)).forEach(s -> active.add(Feature.valueOf(s.getFeature())));
            return new FacilityOverview(id, rs.getString("code"), rs.getString("name"), active, subs);
        }).list();
    }

    @Transactional(readOnly = true)
    public boolean isEnabled(UUID facilityId, Feature feature) {
        if (facilityId == null) return false;
        return repo.findByFacilityIdAndFeature(facilityId, feature.name()).map(s -> s.isActiveAt(Instant.now())).orElse(false);
    }

    /** Throws 403 unless the current user's facility holds the feature. Called by {@link RequiresFeature} and by services that gate sub-features. */
    @Transactional(readOnly = true)
    public void require(Feature feature) {
        var user = CurrentUser.require();
        if (!isEnabled(user.facilityId(), feature)) {
            throw ApiException.forbidden("entitlement-required", "Your facility is not subscribed to " + feature.name());
        }
    }

    @Transactional(readOnly = true)
    public Set<Feature> enabledFor(UUID facilityId) {
        Set<Feature> out = EnumSet.noneOf(Feature.class);
        if (facilityId == null) return out;
        Instant now = Instant.now();
        for (Subscription s : repo.findByFacilityId(facilityId)) if (s.isActiveAt(now)) out.add(Feature.valueOf(s.getFeature()));
        return out;
    }

    @Transactional(readOnly = true)
    public List<Subscription> subscriptionsOf(UUID facilityId) { return repo.findByFacilityId(facilityId); }

    /** Activate, extend or suspend. Post-deployment HRMS activation is exactly this call; no clinical/billing table changes. */
    @Transactional
    public Subscription set(UUID facilityId, Feature feature, boolean active, Instant endsAt) {
        if (feature == Feature.CORE_HMS && !active) throw ApiException.unprocessable("core-required", "The core product cannot be suspended here; contact the vendor to offboard a facility");
        var sub = repo.findByFacilityIdAndFeature(facilityId, feature.name()).orElseGet(() -> {
            var s = new Subscription();
            s.setId(UUID.randomUUID());
            s.setFacilityId(facilityId);
            s.setFeature(feature.name());
            return s;
        });
        String before = sub.getStatus();
        sub.setStatus(active ? "ACTIVE" : "SUSPENDED");
        sub.setEndsAt(endsAt);
        var u = CurrentUser.orNull();
        sub.setUpdatedBy(u == null ? null : u.id());
        sub.setUpdatedAt(Instant.now());
        repo.save(sub);
        audit.event(active ? "ENTITLEMENT_ACTIVATE" : "ENTITLEMENT_SUSPEND", "Subscription").resource(facilityId + ":" + feature)
                .diff(before, sub.getStatus()).commit();
        return sub;
    }
}
