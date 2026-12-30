import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';

const A = `${API_BASE}/api/v1`;

export type PatientScope = 'today' | 'upcoming' | 'attended';
export interface NextAppointment { id: string; startAt: string; endAt: string; type: string; status: string; }
export interface MyPatient { patientId: string; patientName: string; lastVisitAt: string | null; nextAppointment: NextAppointment | null; visits: number; }
export interface ScheduleAppointment { id: string; patientId: string; patientName: string; type: string; status: string; startAt: string; endAt: string; reason: string | null; }
export interface MySchedule { date: string; shifts: { start: string; end: string }[]; appointments: ScheduleAppointment[]; }

@Injectable({ providedIn: 'root' })
export class MyPatientsApi {
  private readonly http = inject(HttpClient);

  patients(scope: PatientScope, q: string): Observable<MyPatient[]> {
    let p = new HttpParams().set('scope', scope);
    if (q) p = p.set('q', q);
    return this.http.get<MyPatient[]>(`${A}/my/patients`, { params: p });
  }
  schedule(date: string): Observable<MySchedule> { return this.http.get<MySchedule>(`${A}/my/schedule`, { params: new HttpParams().set('date', date) }); }
}
