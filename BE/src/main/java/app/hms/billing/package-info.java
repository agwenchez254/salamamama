/**
 * Invoicing, adjustments, payer claims and KRA eTIMS fiscalization. Isolated from clinical aggregates: it learns about
 * care only through the patient module's {@code EncounterClosed} event and public API, and payer/tax integrations sit
 * behind ports ({@code ClaimGateway}; eTIMS lives in the fiscal_etims module).
 */
@org.springframework.modulith.ApplicationModule(displayName = "Billing & Fiscalization", allowedDependencies = {"patient", "fiscal_etims", "entitlements", "audit", "shared"})
package app.hms.billing;
