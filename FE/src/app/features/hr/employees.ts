import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthStore } from '../../core/auth.store';
import { API_BASE } from '../../core/environment';
import { EmployeeView } from '../../core/models';

/** HRMS employees. Bank accounts and full PINs are write-only here: the server masks or omits them on every read. */
@Component({
  selector: 'ul-employees',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-4">Employees</h1>
    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }
    @if (message(); as m) { <p role="status" class="mb-2">{{ m }}</p> }

    @if (auth.hasAnyRole('HR_MANAGER')) {
      <details class="mb-4 rounded-lg border border-border bg-card p-3">
        <summary class="cursor-pointer font-medium">Add employee</summary>
        <form class="mt-3 grid gap-3 sm:grid-cols-2" (ngSubmit)="create()">
          <label class="grid gap-1 text-sm">Employee number<input name="no" required [(ngModel)]="f.employeeNo" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm">Full name<input name="fn" required [(ngModel)]="f.fullName" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm">Job title<input name="jt" [(ngModel)]="f.jobTitle" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm">Hired on<input type="date" name="ho" required [(ngModel)]="f.hiredOn" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm">Basic salary (KES)<input type="number" min="0" step="0.01" name="bs" required [(ngModel)]="f.basicSalary" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm">Pay profile
            <select name="pp" [(ngModel)]="f.payProfile" class="rounded-md border border-border px-2 py-1">
              <option value="WITH_ALLOWANCES">With allowances</option><option value="WITHOUT_ALLOWANCES">Without allowances</option></select></label>
          <label class="grid gap-1 text-sm">House allowance (KES, optional)<input type="number" min="0" step="0.01" name="ha" [(ngModel)]="f.houseAllowance" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm">KRA PIN<input name="pin" autocomplete="off" [(ngModel)]="f.kraPin" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm">Bank code<input name="bc" [(ngModel)]="f.bankCode" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm">Bank account<input name="ba" autocomplete="off" [(ngModel)]="f.bankAccount" class="rounded-md border border-border px-2 py-1" /></label>
          <label class="grid gap-1 text-sm sm:col-span-2">Linked user ID (optional, lets the employee see their own payslips)<input name="uid" [(ngModel)]="f.userId" class="rounded-md border border-border px-2 py-1" /></label>
          <div class="sm:col-span-2"><button type="submit" class="rounded-md bg-primary px-4 py-2 text-primary-foreground">Save employee</button></div>
        </form>
      </details>
    }

    <div class="overflow-x-auto rounded-lg border border-border bg-card">
      <table class="w-full text-left text-sm">
        <caption class="sr-only">Employees of this facility</caption>
        <thead class="bg-muted">
          <tr><th scope="col" class="p-3">No.</th><th scope="col" class="p-3">Name</th><th scope="col" class="p-3">Title</th>
              <th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Pay profile</th><th scope="col" class="p-3">KRA PIN</th></tr>
        </thead>
        <tbody>
          @for (e of rows(); track e.id) {
            <tr class="clickable border-t border-border" tabindex="0" role="link" [attr.aria-label]="'Open ' + e.fullName"
                (click)="openEmployee(e.id)" (keydown.enter)="openEmployee(e.id)">
              <td class="p-3">{{ e.employeeNo }}</td><th scope="row" class="p-3 font-normal">{{ e.fullName }}</th>
              <td class="p-3">{{ e.jobTitle ?? '-' }}</td><td class="p-3">{{ e.status }}</td>
              <td class="p-3">{{ e.payProfile === 'WITH_ALLOWANCES' ? 'With allowances' : 'Without allowances' }}</td>
              <td class="p-3">{{ e.kraPinMasked ?? '-' }}</td>
            </tr>
          } @empty { <tr><td colspan="6" class="p-6 text-center text-muted-foreground">No employees yet.</td></tr> }
        </tbody>
      </table>
    </div>
  `,
})
export class EmployeesPage implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthStore);
  readonly rows = signal<EmployeeView[]>([]);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  f = { employeeNo: '', fullName: '', jobTitle: '', hiredOn: '', basicSalary: null as number | null, payProfile: 'WITH_ALLOWANCES', houseAllowance: null as number | null,
        kraPin: '', bankCode: '', bankAccount: '', userId: '' };

  protected openEmployee(id: string): void { void this.router.navigate(['/hr/employees', id]); }

  ngOnInit(): void { this.load(); }

  load(): void {
    this.http.get<EmployeeView[]>(`${API_BASE}/api/v1/hr/employees`).subscribe({
      next: (r) => this.rows.set(r),
      error: (e) => this.error.set(e.status === 403 ? 'The HR & Payroll add-on is not active for this facility, or your role cannot view employees.' : 'Could not load employees.'),
    });
  }

  create(): void {
    const f = this.f;
    if (!f.employeeNo || !f.fullName || !f.hiredOn || f.basicSalary === null) { this.error.set('Employee number, name, hire date and salary are required.'); return; }
    const body = {
      employeeNo: f.employeeNo, fullName: f.fullName, jobTitle: f.jobTitle || null, hiredOn: f.hiredOn, basicSalary: f.basicSalary, payProfile: f.payProfile,
      kraPin: f.kraPin || null, bankCode: f.bankCode || null, bankAccount: f.bankAccount || null, userId: f.userId || null,
      allowances: f.houseAllowance ? [{ name: 'House', amount: f.houseAllowance, taxable: true }] : [],
    };
    this.http.post(`${API_BASE}/api/v1/hr/employees`, body).subscribe({
      next: () => { this.error.set(null); this.message.set('Employee saved with a new onboarding checklist.'); this.f = { ...this.f, employeeNo: '', fullName: '', jobTitle: '', basicSalary: null, houseAllowance: null, kraPin: '', bankCode: '', bankAccount: '', userId: '' }; this.load(); },
      error: (e) => this.error.set(e.status === 409 ? 'That employee number already exists.' : e.status === 400 ? 'Some values are invalid (check the user ID format).' : 'Could not save the employee.'),
    });
  }
}
