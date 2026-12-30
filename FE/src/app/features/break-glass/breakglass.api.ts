import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';

export interface Grant {
  id: string; userId: string; patientId: string; justification: string;
  grantedAt: string; expiresAt: string; reviewedAt: string | null;
}

const B = `${API_BASE}/api/v1/break-glass`;

@Injectable({ providedIn: 'root' })
export class BreakGlassApi {
  private readonly http = inject(HttpClient);

  activate(patientId: string, justification: string): Observable<Grant> { return this.http.post<Grant>(B, { patientId, justification }); }
  pending(): Observable<Grant[]> { return this.http.get<Grant[]>(`${B}/pending-review`); }
  review(id: string): Observable<void> { return this.http.post<void>(`${B}/${id}/review`, {}); }
}
