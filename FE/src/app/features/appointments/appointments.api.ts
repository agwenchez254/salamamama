import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';

const A = `${API_BASE}/api/v1`;

export type AppointmentType = 'ANC' | 'PNC' | 'OPD' | 'FOLLOW_UP';
export type AppointmentStatus = 'BOOKED' | 'CHECKED_IN' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

export interface Appointment {
  id: string; patientId: string; practitionerId: string; type: AppointmentType; status: AppointmentStatus;
  startAt: string; endAt: string; reason: string | null; version: number;
}
export interface BookBody { patientId: string; practitionerId: string; type: AppointmentType; startAt: string; endAt: string; reason: string | null; }
export interface Practitioner { id: string; fullName: string; role: string; }

@Injectable({ providedIn: 'root' })
export class AppointmentsApi {
  private readonly http = inject(HttpClient);

  list(from: Date, to: Date, practitionerId?: string): Observable<Appointment[]> {
    let p = new HttpParams().set('from', from.toISOString()).set('to', to.toISOString());
    if (practitionerId) p = p.set('practitionerId', practitionerId);
    return this.http.get<Appointment[]>(`${A}/appointments`, { params: p });
  }
  book(b: BookBody): Observable<Appointment> { return this.http.post<Appointment>(`${A}/appointments`, b); }
  reschedule(id: string, startAt: string, endAt: string): Observable<Appointment> { return this.http.post<Appointment>(`${A}/appointments/${id}/reschedule`, { startAt, endAt }); }
  transition(id: string, action: 'check-in' | 'complete' | 'cancel' | 'no-show'): Observable<Appointment> { return this.http.post<Appointment>(`${A}/appointments/${id}/${action}`, {}); }
  practitioners(): Observable<Practitioner[]> { return this.http.get<Practitioner[]>(`${A}/auth/practitioners`); }
}
