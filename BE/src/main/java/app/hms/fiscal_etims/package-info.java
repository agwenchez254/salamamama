/**
 * KRA eTIMS fiscalization boundary (OSCU/VSCU adapters sit behind {@link app.hms.fiscal_etims.FiscalizationPort}).
 * Other modules enqueue through {@link app.hms.fiscal_etims.FiscalQueue} with a self-contained snapshot; this module
 * never touches clinical or billing tables, and nothing clinical ever waits on it.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Fiscal eTIMS", allowedDependencies = {"audit", "entitlements", "shared"})
package app.hms.fiscal_etims;
