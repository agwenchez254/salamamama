/**
 * Subscription entitlements. Features are enforced server-side on every request ({@link app.hms.entitlements.RequiresFeature});
 * UI route hiding is a convenience only. Public API: {@link app.hms.entitlements.Feature},
 * {@link app.hms.entitlements.RequiresFeature}, {@link app.hms.entitlements.EntitlementService}.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Entitlements", allowedDependencies = {"audit", "shared"})
package app.hms.entitlements;
