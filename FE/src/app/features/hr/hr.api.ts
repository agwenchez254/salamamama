import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE } from '../../core/environment';
import { EmployeeView } from '../../core/models';

const H = `${API_BASE}/api/v1/hr`;

export type EmployeeStatus = 'ACTIVE' | 'OFFBOARDING' | 'EXITED';
export interface Employee extends Omit<EmployeeView, 'status'> { status: EmployeeStatus; hiredOn: string | null; exitedOn: string | null; email: string | null; }
export interface ChecklistItem { id: string; sortNo: number; label: string; checked: boolean; checkedBy: string | null; checkedAt: string | null; }
export interface Checklist { id: string; employeeId: string; createdBy: string; createdAt: string; items: ChecklistItem[]; }
export interface Asset { id: string; facilityId: string; assetTag: string; serialNo: string | null; category: string; description: string; status: string; }
export interface AssetAssignment { id: string; assetId: string; employeeId: string; assignedAt: string; assignedBy: string; returnedAt: string | null; clearedBy: string | null; conditionNote: string | null; }
export interface AssetBody { assetTag: string; serialNo: string | null; category: string; description: string; }

@Injectable({ providedIn: 'root' })
export class HrApi {
  private readonly http = inject(HttpClient);

  employees(): Observable<Employee[]> { return this.http.get<Employee[]>(`${H}/employees`); }
  onboarding(id: string): Observable<Checklist[]> { return this.http.get<Checklist[]>(`${H}/employees/${id}/onboarding`); }
  tick(id: string, itemId: string): Observable<Checklist> { return this.http.post<Checklist>(`${H}/employees/${id}/onboarding/${itemId}/check`, {}); }
  custody(id: string): Observable<AssetAssignment[]> { return this.http.get<AssetAssignment[]>(`${H}/employees/${id}/custody`); }
  startOffboarding(id: string): Observable<Employee> { return this.http.post<Employee>(`${H}/employees/${id}/offboarding/start`, {}); }
  completeOffboarding(id: string, exitedOn: string | null): Observable<Employee> {
    return this.http.post<Employee>(`${H}/employees/${id}/offboarding/complete`, exitedOn ? { exitedOn } : {});
  }

  assets(): Observable<Asset[]> { return this.http.get<Asset[]>(`${H}/assets`); }
  registerAsset(b: AssetBody): Observable<Asset> { return this.http.post<Asset>(`${H}/assets`, b); }
  assign(assetId: string, employeeId: string): Observable<AssetAssignment> { return this.http.post<AssetAssignment>(`${H}/assets/${assetId}/assign`, { employeeId }); }
  returnAsset(assetId: string, conditionNote: string | null): Observable<AssetAssignment> { return this.http.post<AssetAssignment>(`${H}/assets/${assetId}/return`, { conditionNote }); }
}
