import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';
import { PageResponse } from '../../core/models';

const A = `${API_BASE}/api/v1`;

export type Sex = 'female' | 'male' | 'other' | 'unknown';
export type EncounterClass = 'OPD' | 'IPD' | 'EMERGENCY';

export interface PatientListItem { id: string; mrn: string; givenName: string; familyName: string; birthDate: string; sex: string; }
export interface Patient extends PatientListItem { phone: string | null; nationalId: string | null; address: string | null; facilityId: string; }
export interface RegisterBody { givenName: string; familyName: string; birthDate: string; sex: Sex; phone: string | null; nationalId: string | null; address: string | null; }
export interface Consent { id: string; purpose: string; lawfulBasis: string; recipient: string | null; granted: boolean; grantedAt: string; }
export interface ConsentBody { purpose: string; lawfulBasis: string; recipient: string | null; granted: boolean; }
export interface Ward { id: string; code: string; name: string; type: string; }
export interface Bed { id: string; label: string; }
export interface OpenEncounterBody { patientId: string; encounterClass: EncounterClass; wardId: string | null; priority: number | null; chiefComplaint: string | null; }
export interface EncounterView { id: string; patientId: string; encounterClass: string; status: string; priority: number; }

/** Server errors arrive as problem+json; show the server's own explanation (it never contains clinical data). */
export function problemText(e: unknown, fallback: string): string {
  if (e instanceof HttpErrorResponse) {
    if (e.status === 0) return 'Cannot reach the server.';
    if (e.status === 403) return 'Your role or facility does not allow this.';
    const detail = (e.error as { detail?: string; message?: string } | null);
    return detail?.detail ?? detail?.message ?? fallback;
  }
  return fallback;
}

@Injectable({ providedIn: 'root' })
export class PatientsApi {
  private readonly http = inject(HttpClient);

  search(q: string): Observable<PageResponse<PatientListItem>> {
    return this.http.get<PageResponse<PatientListItem>>(`${A}/patients`, { params: new HttpParams().set('q', q).set('size', 25) });
  }
  register(b: RegisterBody): Observable<Patient> { return this.http.post<Patient>(`${A}/patients`, b); }
  get(id: string): Observable<Patient> { return this.http.get<Patient>(`${A}/patients/${id}`); }
  consents(id: string): Observable<Consent[]> { return this.http.get<Consent[]>(`${A}/patients/${id}/consents`); }
  recordConsent(id: string, b: ConsentBody): Observable<Consent> { return this.http.post<Consent>(`${A}/patients/${id}/consents`, b); }
  wards(): Observable<Ward[]> { return this.http.get<Ward[]>(`${A}/wards`); }
  openEncounter(b: OpenEncounterBody): Observable<EncounterView> { return this.http.post<EncounterView>(`${A}/encounters`, b); }
  triage(encounterId: string, priority: number): Observable<EncounterView> { return this.http.post<EncounterView>(`${A}/encounters/${encounterId}/triage`, { priority }); }
  start(encounterId: string): Observable<EncounterView> { return this.http.post<EncounterView>(`${A}/encounters/${encounterId}/start`, {}); }
  freeBeds(wardId: string): Observable<Bed[]> { return this.http.get<Bed[]>(`${A}/wards/${wardId}/free-beds`); }
  admit(encounterId: string, wardId: string, bedId: string): Observable<EncounterView> { return this.http.post<EncounterView>(`${A}/encounters/${encounterId}/admit`, { wardId, bedId }); }
  /** Discharge: ends the visit and frees the bed. Billing opens its draft afterwards and never delays this call. */
  close(encounterId: string): Observable<EncounterView> { return this.http.post<EncounterView>(`${A}/encounters/${encounterId}/close`, {}); }
}
