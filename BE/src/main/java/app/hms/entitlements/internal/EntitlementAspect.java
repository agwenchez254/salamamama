package app.hms.entitlements.internal;

import app.hms.entitlements.EntitlementService;
import app.hms.entitlements.RequiresFeature;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Runs before method security so un-entitled tenants get a uniform 403 regardless of role. */
@Aspect
@Component
@Order(0)
class EntitlementAspect {
    private final EntitlementService entitlements;

    EntitlementAspect(EntitlementService entitlements) { this.entitlements = entitlements; }

    @Before("@annotation(gate)")
    void onMethod(RequiresFeature gate) { entitlements.require(gate.value()); }

    @Before("@within(gate) && !@annotation(app.hms.entitlements.RequiresFeature)")
    void onClass(RequiresFeature gate) { entitlements.require(gate.value()); }
}
