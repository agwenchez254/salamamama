import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';
import { PageResponse } from '../../core/models';

export interface AuditEvent {
  id: string; occurredAt: string; actorId: string | null; actorUsername: string | null; actorRoles: string | null;
  action: string; resourceType: string; resourceId: string | null; patientId: string | null; outcome: string;
  reason: string | null; sourceIp: string | null; breakGlass: boolean;
}

export interface AuditFilter { patientId: string; actorId: string; breakGlassOnly: boolean; from: string; to: string; page: number; }

@Injectable({ providedIn: 'root' })
export class AuditApi {
  private readonly http = inject(HttpClient);

  search(f: AuditFilter): Observable<PageResponse<AuditEvent>> {
    let p = new HttpParams().set('page', f.page).set('size', 50).set('breakGlassOnly', f.breakGlassOnly);
    if (f.patientId) p = p.set('patientId', f.patientId);
    if (f.actorId) p = p.set('actorId', f.actorId);
    if (f.from) p = p.set('from', new Date(f.from).toISOString());
    if (f.to) p = p.set('to', new Date(f.to).toISOString());
    return this.http.get<PageResponse<AuditEvent>>(`${API_BASE}/api/v1/audit`, { params: p });
  }
}
