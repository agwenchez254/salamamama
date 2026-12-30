import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { API_BASE } from '../../core/environment';
import { PageResponse } from '../../core/models';

export type FiscalStatus = 'PENDING_FISCALIZATION' | 'FISCALIZED' | 'FAILED_RETRYABLE' | 'RECONCILIATION_REQUIRED' | 'NOT_REQUIRED';

export interface FiscalDoc {
  id: string; referenceId: string; referenceType: string; docType: 'INVOICE' | 'CREDIT_NOTE' | 'DEBIT_NOTE'; status: FiscalStatus; attempts: number;
  nextAttemptAt: string | null; lastError: string | null; etimsInvoiceNo: string | null; receiptNo: string | null; controlCode: string | null;
  verificationUrl: string | null; fiscalizedAt: string | null; deadLetteredAt: string | null;
}
export interface InvoiceLine { lineNo: number; description: string; quantity: number; unitPrice: number; taxClass: string | null; taxRate: number | null; taxAmount: number; lineTotal: number; }
export interface Invoice {
  id: string; number: string; patientId: string; status: 'DRAFT' | 'ISSUED' | 'PAID' | 'VOID'; currency: string; subtotal: number; taxTotal: number; total: number;
  issuedAt: string | null; fiscalStatus: FiscalStatus; lines: InvoiceLine[]; fiscalDocuments: FiscalDoc[]; version: number;
}
export interface LineInput { description: string; quantity: number; unitPrice: number; taxClass: string; taxRate: number; }

const B = `${API_BASE}/api/v1/billing`;
const F = `${API_BASE}/api/v1/fiscal`;

@Injectable({ providedIn: 'root' })
export class BillingApi {
  private readonly http = inject(HttpClient);
  invoices(patientId: string) { return this.http.get<Invoice[]>(`${B}/patients/${patientId}/invoices`); }
  createDraft(patientId: string, lines: LineInput[], key: string) {
    return this.http.post<Invoice>(`${B}/invoices`, { patientId, lines }, { headers: { 'Idempotency-Key': key } });
  }
  issue(id: string) { return this.http.post<Invoice>(`${B}/invoices/${id}/issue`, {}); }
  pay(id: string) { return this.http.post<Invoice>(`${B}/invoices/${id}/pay`, {}); }
  voidDraft(id: string, reason: string) { return this.http.post<Invoice>(`${B}/invoices/${id}/void`, { reason }); }
  creditNote(id: string, amount: number, reason: string, key: string) {
    return this.http.post(`${B}/invoices/${id}/adjustments`, { type: 'CREDIT_NOTE', amount, reason }, { headers: { 'Idempotency-Key': key } });
  }

  fiscalQueue(statuses: FiscalStatus[], page: number) {
    let p = new HttpParams().set('page', page).set('size', 20).set('sort', 'createdAt,desc');
    for (const s of statuses) p = p.append('status', s);
    return this.http.get<PageResponse<FiscalDoc>>(`${F}/documents`, { params: p });
  }
  requeue(id: string, reason: string) { return this.http.post<FiscalDoc>(`${F}/documents/${id}/reconcile`, { action: 'REQUEUE', reason }); }
  markFiscalized(id: string, etimsInvoiceNo: string, receiptNo: string, controlCode: string, reason: string) {
    return this.http.post<FiscalDoc>(`${F}/documents/${id}/reconcile`, { action: 'MARK_FISCALIZED', etimsInvoiceNo, receiptNo, controlCode, reason });
  }
  retryNow() { return this.http.post<{ attempted: number }>(`${F}/documents/drain`, {}); }
}
