import { Feature, Role } from '../core/models';

export interface NavItem { label: string; path: string; feature?: Feature; roles?: Role[]; blurb: string; icon: string; }

/** Single source for the menu and the home page. The server re-checks both the feature and the role on every call. */
export const NAV: NavItem[] = [
  { label: 'Subscriptions', path: '/platform/subscriptions', roles: ['SUPER_ADMIN'], blurb: 'Switch add-on modules on or off per facility.', icon: 'ph-toggle-right' },
  { label: 'Patients', path: '/patients', feature: 'CORE_HMS', roles: ['RECEPTIONIST', 'OB_GYN', 'MIDWIFE', 'NURSE'], blurb: 'Register, record consent and check patients in.', icon: 'ph-user-plus' },
  { label: 'Ward queue', path: '/queue', feature: 'CORE_HMS', roles: ['ADMIN', 'OB_GYN', 'MIDWIFE', 'NURSE', 'RECEPTIONIST'], blurb: 'Patients waiting, by priority.', icon: 'ph-list-checks' },
  { label: 'Appointments', path: '/appointments', feature: 'CORE_HMS', roles: ['RECEPTIONIST', 'OB_GYN', 'MIDWIFE', 'NURSE'], blurb: 'Book, move and check in booked visits.', icon: 'ph-calendar-dots' },
  { label: 'Duty roster', path: '/roster', feature: 'CORE_HMS', roles: ['ADMIN', 'OB_GYN', 'MIDWIFE', 'NURSE', 'RECEPTIONIST'], blurb: 'Who is on duty, by day and hour.', icon: 'ph-calendar-check' },
  { label: 'My patients', path: '/my-patients', feature: 'CORE_HMS', roles: ['OB_GYN', 'MIDWIFE', 'NURSE'], blurb: 'Patients booked with you and those you have attended.', icon: 'ph-stethoscope' },
  { label: 'Book appointment', path: '/book', feature: 'CORE_HMS', roles: ['PATIENT_MOTHER'], blurb: 'Choose a doctor on duty and a free time.', icon: 'ph-calendar-plus' },
  { label: 'My care', path: '/my-care', feature: 'MATERNAL_SALAMAMAMA', roles: ['PATIENT_MOTHER'], blurb: 'Your pregnancy, visits and vaccines.', icon: 'ph-heart' },
  { label: 'Mothers (SalamaMama)', path: '/maternal', feature: 'MATERNAL_SALAMAMAMA', roles: ['OB_GYN', 'MIDWIFE', 'NURSE'], blurb: 'Antenatal, delivery and postpartum care.', icon: 'ph-baby' },
  { label: 'Escalations', path: '/maternal/escalations', feature: 'MATERNAL_SALAMAMAMA', roles: ['OB_GYN', 'MIDWIFE', 'NURSE'], blurb: 'Clinical alerts that need a response.', icon: 'ph-warning-circle' },
  { label: 'Invoices', path: '/billing', feature: 'CORE_HMS', roles: ['BILLING'], blurb: 'Invoices, payments and credit notes.', icon: 'ph-receipt' },
  { label: 'eTIMS queue', path: '/fiscal', feature: 'ETIMS_SHA_CONNECTOR', roles: ['BILLING', 'ADMIN'], blurb: 'KRA fiscalization and reconciliation.', icon: 'ph-seal-check' },
  { label: 'Emergency access', path: '/break-glass', roles: ['OB_GYN', 'MIDWIFE', 'NURSE', 'ADMIN'], blurb: 'Open a record outside your facility with a stated reason, and review those requests.', icon: 'ph-lifebuoy' },
  { label: 'Audit log', path: '/audit', roles: ['ADMIN', 'SUPER_ADMIN'], blurb: 'Who accessed or changed what, and when.', icon: 'ph-scroll' },
  { label: 'Employees', path: '/hr/employees', feature: 'HRMS_PAYROLL_ADDON', roles: ['HR_MANAGER', 'LINE_MANAGER', 'PAYROLL_PREPARER', 'FINANCE_APPROVER', 'AUDITOR'], blurb: 'Staff records and onboarding.', icon: 'ph-users-three' },
  { label: 'Assets', path: '/hr/assets', feature: 'HRMS_PAYROLL_ADDON', roles: ['HR_MANAGER', 'AUDITOR'], blurb: 'Equipment register, assignment and returns.', icon: 'ph-laptop' },
  { label: 'Payroll', path: '/payroll', feature: 'HRMS_PAYROLL_ADDON', roles: ['PAYROLL_PREPARER', 'FINANCE_APPROVER', 'AUDITOR'], blurb: 'Payroll batches, approval and bank results.', icon: 'ph-wallet' },
  { label: 'My payslips', path: '/payroll/my-payslips', feature: 'HRMS_PAYROLL_ADDON', roles: ['EMPLOYEE'], blurb: 'Your released payslips.', icon: 'ph-file-text' },
];

export const FEATURES: { id: Feature; label: string; icon: string }[] = [
  { id: 'CORE_HMS', label: 'Core HMS', icon: 'ph-hospital' },
  { id: 'MATERNAL_SALAMAMAMA', label: 'SalamaMama maternal care', icon: 'ph-baby' },
  { id: 'ETIMS_SHA_CONNECTOR', label: 'eTIMS and SHA connector', icon: 'ph-seal-check' },
  { id: 'HRMS_PAYROLL_ADDON', label: 'HR and Payroll', icon: 'ph-users-three' },
];
