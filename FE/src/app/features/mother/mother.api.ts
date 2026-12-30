import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, of } from 'rxjs';
import { API_BASE } from '../../core/environment';

const M = `${API_BASE}/api/v1/maternal`;

export interface MyDetails { id: string; givenName: string; familyName: string; mrn: string; birthDate: string; }
export interface MyEpisode { id: string; edd: string; status: string; gravida: number; parity: number; gestationalDays: number; }
export interface MyAncVisit { id: string; visitNumber: number; scheduledDate: string; performedAt: string | null; status: string; }
export interface MyPostpartumVisit { id: string; type: string; dueAt: string; windowEnd: string; status: string; completedAt: string | null; }
export interface MyDelivery { id: string; deliveredAt: string; outcome: string; newborns: { id: string; sex: string }[]; }
export interface MyImmunization {
  id: string; vaccine: { display?: string | null; code?: string | null } | null; doseNumber: number; dueDate: string; status: string;
  overdue: boolean; administeredAt: string | null;
}

/** Read-only calls the server already allows for the PATIENT_MOTHER role. */
@Injectable({ providedIn: 'root' })
export class MotherApi {
  private readonly http = inject(HttpClient);

  me(patientId: string): Observable<MyDetails> { return this.http.get<MyDetails>(`${API_BASE}/api/v1/patients/${patientId}`); }
  episodes(patientId: string): Observable<MyEpisode[]> { return this.http.get<MyEpisode[]>(`${M}/patients/${patientId}/episodes`); }
  anc(episodeId: string): Observable<MyAncVisit[]> { return this.http.get<MyAncVisit[]>(`${M}/episodes/${episodeId}/anc-visits`); }
  postpartum(episodeId: string): Observable<MyPostpartumVisit[]> { return this.http.get<MyPostpartumVisit[]>(`${M}/episodes/${episodeId}/postpartum-visits`); }
  /** 404 simply means no delivery has been recorded yet. */
  delivery(episodeId: string): Observable<MyDelivery | null> { return this.http.get<MyDelivery>(`${M}/episodes/${episodeId}/delivery`).pipe(catchError(() => of(null))); }
  immunizations(patientId: string): Observable<MyImmunization[]> { return this.http.get<MyImmunization[]>(`${M}/patients/${patientId}/immunizations`); }
}
