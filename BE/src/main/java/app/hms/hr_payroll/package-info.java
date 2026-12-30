/**
 * Optional HRMS & Payroll add-on (feature {@code HRMS_PAYROLL_ADDON}). Payroll is calculated and disbursed here; accounting is
 * decoupled through {@link app.hms.hr_payroll.AccountingJournalPort} (an idempotent summary journal), not an embedded ledger.
 * Touches no clinical or billing table and holds no foreign key into another module.
 */
@org.springframework.modulith.ApplicationModule(displayName = "HR & Payroll (add-on)", allowedDependencies = {"audit", "entitlements", "shared"})
package app.hms.hr_payroll;
