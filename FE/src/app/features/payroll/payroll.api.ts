import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { API_BASE } from '../../core/environment';

export type BatchStatus = 'DRAFT' | 'LOCKED' | 'PENDING_APPROVAL' | 'SIGNED_APPROVED' | 'SENT_TO_BANK_AWAITING_DISBURSEMENT' | 'PARTIALLY_DISBURSED' | 'DISBURSED' | 'FAILED' | 'CANCELLED';
export interface PayLine {
  id: string; employeeNo: string; fullName: string; period: string; gross: number; paye: number; nssf: number; shif: number; ahl: number; net: number;
  bankStatus: 'PENDING' | 'SETTLED' | 'FAILED'; failureReason: string | null; bankRef: string | null; payslipReleased: boolean; retriedInBatch: string | null; hasBankAccount: boolean;
}
export interface Batch {
  id: string; period: string; status: BatchStatus; parentBatchId: string | null; preparedBy: string; approvedBy: string | null; totalGross: number; totalNet: number;
  bankFileSha256: string | null; lockedAt: string | null; approvedAt: string | null; sentAt: string | null; rejectedReason: string | null; lines: PayLine[];
}
export interface RuleSet { id: string; code: string; effectiveFrom: string; verified: boolean; notes: string | null; }
export interface StatementRow { bankRef: string; lineId: string; status: 'SETTLED' | 'FAILED'; reason?: string; }

const P = `${API_BASE}/api/v1/payroll`;
const H = `${API_BASE}/api/v1/hr`;

@Injectable({ providedIn: 'root' })
export class PayrollApi {
  private readonly http = inject(HttpClient);
  ruleSets() { return this.http.get<RuleSet[]>(`${P}/rule-sets`); }
  attest(id: string, evidence: string) { return this.http.post<RuleSet>(`${P}/rule-sets/${id}/attest`, { evidence }); }
  batches() { return this.http.get<Batch[]>(`${P}/batches`); }
  batch(id: string) { return this.http.get<Batch>(`${P}/batches/${id}`); }
  create(period: string, key: string) { return this.http.post<Batch>(`${P}/batches`, { period }, { headers: { 'Idempotency-Key': key } }); }
  step(id: string, action: 'lock' | 'submit' | 'approve' | 'send') { return this.http.post<Batch>(`${P}/batches/${id}/${action}`, {}); }
  reject(id: string, reason: string) { return this.http.post<Batch>(`${P}/batches/${id}/reject`, { reason }); }
  bankFile(id: string) { return this.http.get(`${P}/batches/${id}/bank-file`, { responseType: 'blob' }); }
  ingest(id: string, rows: StatementRow[]) { return this.http.post<Batch>(`${P}/batches/${id}/bank-statement`, { rows }); }
  retry(id: string, key: string) { return this.http.post<Batch>(`${P}/batches/${id}/retry`, {}, { headers: { 'Idempotency-Key': key } }); }
  fixBank(lineId: string, bankCode: string, account: string) { return this.http.post(`${P}/lines/${lineId}/bank-details`, { bankCode, account }); }
  release(lineId: string, overrideReason?: string) { return this.http.post(`${P}/lines/${lineId}/release-payslip`, overrideReason ? { overrideReason } : {}); }
  myPayslips() { return this.http.get<PayLine[]>(`${P}/my/payslips`); }

  createEmployee(body: unknown) { return this.http.post(`${H}/employees`, body); }
}
