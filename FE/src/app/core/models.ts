export type Feature = 'CORE_HMS' | 'MATERNAL_SALAMAMAMA' | 'HRMS_PAYROLL_ADDON' | 'ETIMS_SHA_CONNECTOR';

export type Role =
  | 'SUPER_ADMIN' | 'ADMIN' | 'OB_GYN' | 'MIDWIFE' | 'NURSE' | 'RECEPTIONIST' | 'BILLING' | 'PATIENT_MOTHER'
  | 'HR_MANAGER' | 'LINE_MANAGER' | 'PAYROLL_PREPARER' | 'FINANCE_APPROVER' | 'EMPLOYEE' | 'AUDITOR';

export interface UserView { id: string; username: string; fullName: string; roles: Role[]; facilityId: string | null; patientId: string | null; }
export interface Tokens { accessToken: string; refreshToken: string; expiresInSeconds: number; user: UserView; }
export interface MyEntitlements { facilityId: string | null; features: Feature[]; }

export interface PageResponse<T> { items: T[]; page: number; size: number; totalItems: number; totalPages: number; sort: string | null; }

export interface QueueItem {
  encounterId: string; patientId: string; mrn: string; patientName: string; priority: number;
  status: string; startedAt: string; waitMinutes: number; wardId: string | null; chiefComplaint: string | null;
}

export interface EmployeeView {
  id: string; employeeNo: string; fullName: string; jobTitle: string | null; department: string | null;
  status: string; payProfile: string; basicSalary: number | null; kraPinMasked: string | null;
}

/** RFC 9457 problem details returned by the API. */
export interface Problem { type?: string; title?: string; detail?: string; status?: number; code?: string; }
