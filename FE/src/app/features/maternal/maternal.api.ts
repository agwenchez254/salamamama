import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';
import { PageResponse } from '../../core/models';

const M = `${API_BASE}/api/v1/maternal`;

export interface PatientListItem { id: string; mrn: string; givenName: string; familyName: string; birthDate: string; sex: string; }
export interface Episode {
  id: string; patientId: string; lmp: string | null; edd: string; eddMethod: string; gravida: number; parity: number; abortions: number;
  status: string; riskFlags: string[]; gestationalDays: number; version: number;
}
export interface AncVisit {
  id: string; visitNumber: number; scheduledDate: string; performedAt: string | null; status: string; gestationalDays: number | null;
  fundalHeightCm: number | null; fetalHeartRate: number | null; fetalMovement: string | null; presentation: string | null; notes: string | null;
}
export interface TimelineItem { kind: string; at: string; title: string; detail: string | null; status: string | null; severity: string | null; refId: string | null; }
export interface Escalation {
  id: string; patientId: string; episodeId: string | null; sourceType: string; severity: 'EMERGENT' | 'URGENT' | 'ELEVATED' | string; reason: string;
  status: 'OPEN' | 'ACKNOWLEDGED' | 'IN_PROGRESS' | 'RESOLVED' | string; raisedAt: string; acknowledgedAt: string | null; resolvedAt: string | null; resolutionNote: string | null;
}
export interface Observation { id: string; effectiveAt: string; value: number | null; unit: string | null; text: string | null; status: string; lateArrival: boolean; }
export interface Recorded { observations: Observation[]; escalations: Escalation[]; }
export interface EpdsResult { id: string; totalScore: number; selfHarmFlag: boolean; riskLevel: string; escalation: Escalation | null; referral: { id: string; type: string; status: string } | null; }
export interface PostpartumVisit { id: string; type: string; dueAt: string; windowEnd: string; status: string; completedAt: string | null; late: boolean; }
export interface Newborn {
  id: string; patientId: string | null; sex: string; apgar1: number | null; apgar5: number | null; birthWeightG: number | null;
  nicuHandoff: boolean; birthRegistrationNo: string | null;
}
export interface Delivery { id: string; deliveredAt: string; mode: string; outcome: string; bloodLossMl: number | null; postpartumVisits: PostpartumVisit[]; newborns: Newborn[]; }
export interface NewbornBody {
  sex: string; apgar1: number | null; apgar5: number | null; birthWeightG: number | null; gestationalWeeks: number | null;
  nicuHandoff: boolean; nicuReason: string | null; birthRegistrationNo: string | null;
}
export interface DeliveryBody { deliveredAt: string; mode: string; outcome: string; bloodLossMl: number | null; complications: string | null; newborns: NewbornBody[]; }
export interface Immunization {
  id: string; vaccine: { system: string | null; code: string | null; display: string | null } | null; doseNumber: number; dueDate: string;
  status: 'DUE' | 'COMPLETED' | 'MISSED' | 'NOT_DONE' | string; overdue: boolean; administeredAt: string | null; origin: string | null;
}
export type ReferralType = 'MENTAL_HEALTH' | 'OBSTETRIC_EMERGENCY' | 'NICU' | 'LACTATION';
export type ReferralStatus = 'REQUESTED' | 'SCHEDULED' | 'ATTENDED' | 'DECLINED' | 'CANCELLED';
export interface Referral {
  id: string; patientId: string; episodeId: string | null; escalationId: string | null; type: ReferralType | string; status: ReferralStatus | string;
  destination: string | null; requestedAt: string; scheduledFor: string | null; attendedAt: string | null;
}
export interface ReferralBody { patientId: string; episodeId: string | null; escalationId: string | null; type: ReferralType; destination: string | null; notes: string | null; }

@Injectable({ providedIn: 'root' })
export class MaternalApi {
  private readonly http = inject(HttpClient);

  searchPatients(q: string): Observable<PageResponse<PatientListItem>> {
    return this.http.get<PageResponse<PatientListItem>>(`${API_BASE}/api/v1/patients`, { params: new HttpParams().set('q', q).set('size', 20) });
  }
  episodes(patientId: string) { return this.http.get<Episode[]>(`${M}/patients/${patientId}/episodes`); }
  openEpisode(body: unknown) { return this.http.post<Episode>(`${M}/episodes`, body); }
  timeline(episodeId: string) { return this.http.get<TimelineItem[]>(`${M}/episodes/${episodeId}/timeline`); }
  ancVisits(episodeId: string) { return this.http.get<AncVisit[]>(`${M}/episodes/${episodeId}/anc-visits`); }
  completeAnc(episodeId: string, visitId: string, body: unknown) { return this.http.post<AncVisit>(`${M}/episodes/${episodeId}/anc-visits/${visitId}/complete`, body); }
  bloodPressure(patientId: string, body: unknown) { return this.http.post<Recorded>(`${M}/patients/${patientId}/observations/blood-pressure`, body); }
  submitEpds(episodeId: string, answers: number[]) { return this.http.post<EpdsResult>(`${M}/episodes/${episodeId}/epds`, { answers }); }
  delivery(episodeId: string) { return this.http.get<Delivery>(`${M}/episodes/${episodeId}/delivery`); }
  recordDelivery(episodeId: string, body: DeliveryBody) { return this.http.post<Delivery>(`${M}/episodes/${episodeId}/delivery`, body); }
  immunizations(patientId: string) { return this.http.get<Immunization[]>(`${M}/patients/${patientId}/immunizations`); }
  administer(id: string, lotNumber: string | null) { return this.http.post<Immunization>(`${M}/immunizations/${id}/administer`, { lotNumber }); }
  referrals(patientId: string) { return this.http.get<Referral[]>(`${M}/patients/${patientId}/referrals`); }
  refer(body: ReferralBody) { return this.http.post<Referral>(`${M}/referrals`, body); }
  referralStatus(id: string, status: ReferralStatus, scheduledFor: string | null) { return this.http.post<Referral>(`${M}/referrals/${id}/status`, { status, scheduledFor }); }
  completePostpartum(id: string, body: unknown) { return this.http.post<PostpartumVisit>(`${M}/postpartum-visits/${id}/complete`, body); }

  escalations(status: string[], sort: string, page: number): Observable<PageResponse<Escalation>> {
    let p = new HttpParams().set('sort', sort).set('page', page).set('size', 20);
    for (const s of status) p = p.append('status', s);
    return this.http.get<PageResponse<Escalation>>(`${M}/escalations`, { params: p });
  }
  escalationAction(id: string, action: 'acknowledge' | 'start' | 'resolve', note?: string) {
    return this.http.post<Escalation>(`${M}/escalations/${id}/${action}`, action === 'resolve' ? { note } : {});
  }
}
