import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';

const A = `${API_BASE}/api/v1`;

export type VisitType = 'ANC' | 'PNC' | 'OPD' | 'FOLLOW_UP';
export interface MyAppointment {
  id: string; practitionerId: string; practitionerName: string; type: VisitType; status: string;
  startAt: string; endAt: string; reason: string | null;
}
export interface BookMine { practitionerId: string; start: string; end?: string; type: VisitType; reason: string | null; }

/** A patient booking and cancelling their own visits. The server checks the doctor's duty hours. */
@Injectable({ providedIn: 'root' })
export class BookingApi {
  private readonly http = inject(HttpClient);

  mine(): Observable<MyAppointment[]> { return this.http.get<MyAppointment[]>(`${A}/my/appointments`); }
  book(b: BookMine): Observable<MyAppointment> { return this.http.post<MyAppointment>(`${A}/my/appointments`, b); }
  cancel(id: string): Observable<MyAppointment> { return this.http.post<MyAppointment>(`${A}/my/appointments/${id}/cancel`, {}); }
}
