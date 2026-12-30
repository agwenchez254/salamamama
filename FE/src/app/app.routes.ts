import { Routes } from '@angular/router';
import { authGuard, featureGuard, roleGuard } from './core/guards';

export const routes: Routes = [
  { path: 'login', loadComponent: () => import('./features/login/login').then((m) => m.LoginPage) },
  {
    path: '',
    canActivate: [authGuard],
    loadComponent: () => import('./shell/shell').then((m) => m.Shell),
    children: [
      { path: '', pathMatch: 'full', loadComponent: () => import('./shell/home').then((m) => m.HomePage) },
      {
        path: 'queue',
        canActivate: [featureGuard('CORE_HMS'), roleGuard('ADMIN', 'OB_GYN', 'MIDWIFE', 'NURSE', 'RECEPTIONIST')],
        loadComponent: () => import('./features/ward-queue/ward-queue').then((m) => m.WardQueuePage),
      },
      {
        path: 'patients',
        canActivate: [featureGuard('CORE_HMS'), roleGuard('RECEPTIONIST', 'OB_GYN', 'MIDWIFE', 'NURSE')],
        children: [
          { path: '', pathMatch: 'full', loadComponent: () => import('./features/patients/patient-list').then((m) => m.PatientListPage) },
          { path: 'new', loadComponent: () => import('./features/patients/register').then((m) => m.RegisterPatientPage) },
          { path: ':patientId', loadComponent: () => import('./features/patients/patient-detail').then((m) => m.PatientDetailPage) },
        ],
      },
      {
        path: 'appointments',
        canActivate: [featureGuard('CORE_HMS'), roleGuard('RECEPTIONIST', 'OB_GYN', 'MIDWIFE', 'NURSE')],
        loadComponent: () => import('./features/appointments/appointments').then((m) => m.AppointmentsPage),
      },
      {
        path: 'roster',
        canActivate: [featureGuard('CORE_HMS'), roleGuard('ADMIN', 'OB_GYN', 'MIDWIFE', 'NURSE', 'RECEPTIONIST')],
        loadComponent: () => import('./features/roster/roster').then((m) => m.RosterPage),
      },
      {
        path: 'book',
        canActivate: [featureGuard('CORE_HMS'), roleGuard('PATIENT_MOTHER')],
        loadComponent: () => import('./features/booking/book-appointment').then((m) => m.BookAppointmentPage),
      },
      {
        path: 'my-patients',
        canActivate: [featureGuard('CORE_HMS'), roleGuard('OB_GYN', 'MIDWIFE', 'NURSE')],
        loadComponent: () => import('./features/my-patients/my-patients').then((m) => m.MyPatientsPage),
      },
      {
        path: 'my-care',
        canActivate: [featureGuard('MATERNAL_SALAMAMAMA'), roleGuard('PATIENT_MOTHER')],
        loadComponent: () => import('./features/mother/my-care').then((m) => m.MyCarePage),
      },
      {
        path: 'audit',
        canActivate: [roleGuard('ADMIN', 'SUPER_ADMIN')],
        loadComponent: () => import('./features/audit/audit-log').then((m) => m.AuditLogPage),
      },
      {
        path: 'break-glass',
        canActivate: [roleGuard('OB_GYN', 'MIDWIFE', 'NURSE', 'ADMIN')],
        loadComponent: () => import('./features/break-glass/break-glass').then((m) => m.BreakGlassPage),
      },
      {
        path: 'maternal',
        canActivate: [featureGuard('MATERNAL_SALAMAMAMA'), roleGuard('OB_GYN', 'MIDWIFE', 'NURSE')],
        children: [
          { path: '', pathMatch: 'full', loadComponent: () => import('./features/maternal/patient-search').then((m) => m.PatientSearchPage) },
          { path: 'patients/:patientId', loadComponent: () => import('./features/maternal/workspace').then((m) => m.MaternalWorkspacePage) },
          { path: 'escalations', loadComponent: () => import('./features/maternal/escalation-queue').then((m) => m.EscalationQueuePage) },
        ],
      },
      {
        path: 'platform/subscriptions',
        canActivate: [roleGuard('SUPER_ADMIN')],
        loadComponent: () => import('./features/platform/subscriptions').then((m) => m.SubscriptionsPage),
      },
      {
        path: 'billing',
        canActivate: [featureGuard('CORE_HMS'), roleGuard('BILLING')],
        children: [
          { path: '', pathMatch: 'full', data: { target: 'billing' }, loadComponent: () => import('./features/maternal/patient-search').then((m) => m.PatientSearchPage) },
          { path: 'patients/:patientId', loadComponent: () => import('./features/billing/patient-invoices').then((m) => m.PatientInvoicesPage) },
        ],
      },
      {
        path: 'fiscal',
        canActivate: [featureGuard('ETIMS_SHA_CONNECTOR'), roleGuard('BILLING', 'ADMIN')],
        loadComponent: () => import('./features/billing/fiscal-queue').then((m) => m.FiscalQueuePage),
      },
      {
        path: 'payroll',
        canActivate: [featureGuard('HRMS_PAYROLL_ADDON')],
        children: [
          { path: '', pathMatch: 'full', canActivate: [roleGuard('PAYROLL_PREPARER', 'FINANCE_APPROVER', 'AUDITOR')], loadComponent: () => import('./features/payroll/batches').then((m) => m.PayrollBatchesPage) },
          { path: 'batches/:id', canActivate: [roleGuard('PAYROLL_PREPARER', 'FINANCE_APPROVER', 'AUDITOR')], loadComponent: () => import('./features/payroll/batch-detail').then((m) => m.BatchDetailPage) },
          { path: 'my-payslips', canActivate: [roleGuard('EMPLOYEE')], loadComponent: () => import('./features/payroll/my-payslips').then((m) => m.MyPayslipsPage) },
        ],
      },
      {
        path: 'hr/employees',
        canActivate: [featureGuard('HRMS_PAYROLL_ADDON'), roleGuard('HR_MANAGER', 'LINE_MANAGER', 'PAYROLL_PREPARER', 'FINANCE_APPROVER', 'AUDITOR')],
        children: [
          { path: '', pathMatch: 'full', loadComponent: () => import('./features/hr/employees').then((m) => m.EmployeesPage) },
          {
            path: ':employeeId',
            canActivate: [roleGuard('HR_MANAGER', 'LINE_MANAGER', 'AUDITOR')],
            loadComponent: () => import('./features/hr/employee-detail').then((m) => m.EmployeeDetailPage),
          },
        ],
      },
      {
        path: 'hr/assets',
        canActivate: [featureGuard('HRMS_PAYROLL_ADDON'), roleGuard('HR_MANAGER', 'AUDITOR')],
        loadComponent: () => import('./features/hr/assets').then((m) => m.AssetsPage),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
