package app.hms.shared.security;

public enum Role {
    // Platform operator: manages facility subscriptions (add-on switching). Has no clinical, billing or HR access.
    SUPER_ADMIN,
    // Core HMS
    ADMIN, OB_GYN, MIDWIFE, NURSE, RECEPTIONIST, BILLING, PATIENT_MOTHER,
    // HRMS & Payroll add-on (HRMS_PAYROLL_ADDON); maker-checker: preparers can never approve their own batches
    HR_MANAGER, LINE_MANAGER, PAYROLL_PREPARER, FINANCE_APPROVER, EMPLOYEE, AUDITOR;

    public boolean isClinical() { return this == OB_GYN || this == MIDWIFE || this == NURSE; }
}
