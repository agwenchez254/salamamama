import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';

const A = `${API_BASE}/api/v1`;

export interface Shift { id: string; userId: string; fullName: string; role: string; dayOfWeek: number; startTime: string; endTime: string; }
export interface ShiftBody { userId: string; dayOfWeek: number; startTime: string; endTime: string; }
export interface OffDay { id: string; userId: string; fullName: string; offDate: string; reason: string | null; }
export interface OffDayBody { userId: string; offDate: string; reason: string | null; }
export interface DutyWindow { start: string; end: string; }
export interface OnDuty { userId: string; fullName: string; role: string; windows: DutyWindow[]; }
export interface Slot { start: string; end: string; }
export interface Practitioner { id: string; fullName: string; role: string; }

/** Duty roster: weekly shifts, days off, who is on duty on a date and which slots are free. */
@Injectable({ providedIn: 'root' })
export class RosterApi {
  private readonly http = inject(HttpClient);

  practitioners(): Observable<Practitioner[]> { return this.http.get<Practitioner[]>(`${A}/auth/practitioners`); }
  shifts(userId?: string): Observable<Shift[]> {
    return this.http.get<Shift[]>(`${A}/roster/shifts`, { params: userId ? new HttpParams().set('userId', userId) : undefined });
  }
  addShift(b: ShiftBody): Observable<Shift> { return this.http.post<Shift>(`${A}/roster/shifts`, b); }
  removeShift(id: string): Observable<void> { return this.http.delete<void>(`${A}/roster/shifts/${id}`); }
  offDays(from?: string, to?: string, userId?: string): Observable<OffDay[]> {
    let p = new HttpParams();
    if (from) p = p.set('from', from);
    if (to) p = p.set('to', to);
    if (userId) p = p.set('userId', userId);
    return this.http.get<OffDay[]>(`${A}/roster/off-days`, { params: p });
  }
  addOffDay(b: OffDayBody): Observable<OffDay> { return this.http.post<OffDay>(`${A}/roster/off-days`, b); }
  removeOffDay(id: string): Observable<void> { return this.http.delete<void>(`${A}/roster/off-days/${id}`); }
  onDuty(date: string): Observable<OnDuty[]> { return this.http.get<OnDuty[]>(`${A}/roster/on-duty`, { params: new HttpParams().set('date', date) }); }
  slots(practitionerId: string, date: string, minutes = 30): Observable<Slot[]> {
    return this.http.get<Slot[]>(`${A}/roster/slots`, { params: new HttpParams().set('practitionerId', practitionerId).set('date', date).set('minutes', minutes) });
  }
}
