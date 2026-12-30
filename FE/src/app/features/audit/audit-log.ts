import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { problemText } from '../patients/patients.api';
import { AuditApi, AuditEvent } from './audit.api';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Read-only access report. The server returns the newest events first and offers no way to change or remove them. */
@Component({
  selector: 'ul-audit-log',
  imports: [ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-1">Audit log</h1>
    <p class="mb-4 text-sm text-muted-foreground">Every read and write of patient data is recorded here. The log cannot be edited or deleted. Shows the last 30 days unless you pick dates.</p>

    <form [formGroup]="form" (ngSubmit)="search()" class="surface mb-4 grid gap-4 p-5 sm:grid-cols-2 lg:grid-cols-3" novalidate>
      <div class="grid gap-2">
        <label for="pid" class="font-medium">Patient ID</label>
        <input id="pid" formControlName="patientId" autocomplete="off" placeholder="Optional" [attr.aria-invalid]="bad('patientId')" aria-describedby="pid-err" />
        @if (bad('patientId')) { <p id="pid-err" class="text-xs text-risk-emergent">That does not look like a valid ID.</p> }
      </div>
      <div class="grid gap-2">
        <label for="aid" class="font-medium">User ID</label>
        <input id="aid" formControlName="actorId" autocomplete="off" placeholder="Optional" [attr.aria-invalid]="bad('actorId')" aria-describedby="aid-err" />
        @if (bad('actorId')) { <p id="aid-err" class="text-xs text-risk-emergent">That does not look like a valid ID.</p> }
      </div>
      <div class="grid gap-2">
        <label for="bg" class="font-medium">Emergency access</label>
        <label class="flex items-center gap-2 rounded-md border border-input px-3 py-2 text-sm"><input id="bg" type="checkbox" formControlName="breakGlassOnly" /> Only emergency (break-glass) access</label>
      </div>
      <div class="grid gap-2">
        <label for="from" class="font-medium">From</label>
        <input id="from" type="datetime-local" formControlName="from" />
      </div>
      <div class="grid gap-2">
        <label for="to" class="font-medium">To</label>
        <input id="to" type="datetime-local" formControlName="to" />
      </div>
      <div class="flex items-end gap-2">
        <button type="submit" class="bg-primary text-primary-foreground" [disabled]="loading()">{{ loading() ? 'Searching...' : 'Search' }}</button>
        <button type="button" class="bare btn" (click)="clear()">Clear</button>
      </div>
    </form>

    @if (error(); as e) { <p role="alert" class="mb-3 text-risk-emergent">{{ e }}</p> }

    <div class="surface overflow-x-auto">
      <table class="w-full text-left text-sm">
        <caption class="sr-only">Audit events, newest first</caption>
        <thead class="bg-muted">
          <tr>
            <th scope="col" class="p-3">When</th><th scope="col" class="p-3">Who</th><th scope="col" class="p-3">Action</th>
            <th scope="col" class="p-3">Record</th><th scope="col" class="p-3">Result</th><th scope="col" class="p-3">Access type</th>
          </tr>
        </thead>
        <tbody>
          @for (e of rows(); track e.id) {
            <tr class="border-t border-border align-top" [class]="e.breakGlass ? 'bg-risk-urgent/5' : ''">
              <td class="p-3 whitespace-nowrap num">{{ e.occurredAt | date: 'dd MMM y, HH:mm:ss' }}</td>
              <td class="p-3">{{ e.actorUsername ?? 'System' }}<span class="block text-xs text-muted-foreground">{{ e.actorRoles ?? '' }}</span></td>
              <td class="p-3">{{ e.action }}</td>
              <td class="p-3">{{ e.resourceType }}@if (e.patientId) { <span class="block text-xs text-muted-foreground num">Patient {{ short(e.patientId) }}</span> }</td>
              <td class="p-3" [class]="e.outcome === 'SUCCESS' ? '' : 'text-risk-urgent'">{{ e.outcome }}</td>
              <td class="p-3">
                @if (e.breakGlass) {
                  <span class="inline-flex items-center gap-1.5 font-medium text-risk-urgent"><i class="ph-fill ph-warning" aria-hidden="true"></i>Emergency access</span>
                  @if (e.reason) { <span class="mt-1 block max-w-xs text-xs text-muted-foreground">{{ e.reason }}</span> }
                } @else { <span class="text-muted-foreground">Normal</span> }
              </td>
            </tr>
          } @empty {
            <tr><td colspan="6" class="p-8 text-center text-muted-foreground">{{ loading() ? 'Loading...' : 'No events match these filters.' }}</td></tr>
          }
        </tbody>
      </table>
    </div>

    <nav aria-label="Pagination" class="mt-3 flex items-center gap-3">
      <button type="button" class="btn disabled:opacity-50" [disabled]="page() === 0 || loading()" (click)="go(page() - 1)">Previous</button>
      <span class="text-sm">Page {{ page() + 1 }} of {{ totalPages() || 1 }} <span class="text-muted-foreground">({{ total() }} events)</span></span>
      <button type="button" class="btn disabled:opacity-50" [disabled]="page() + 1 >= totalPages() || loading()" (click)="go(page() + 1)">Next</button>
    </nav>
  `,
})
export class AuditLogPage implements OnInit {
  private readonly api = inject(AuditApi);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly fb = inject(FormBuilder).nonNullable;

  readonly form = this.fb.group({ patientId: [''], actorId: [''], breakGlassOnly: [false], from: [''], to: [''] });
  readonly rows = signal<AuditEvent[]>([]);
  readonly page = signal(0);
  readonly totalPages = signal(0);
  readonly total = signal(0);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  private readonly submitted = signal(false);

  ngOnInit(): void { this.load(); }

  bad(name: 'patientId' | 'actorId'): boolean {
    const v = this.form.controls[name].value.trim();
    return this.submitted() && v !== '' && !UUID.test(v);
  }

  search(): void {
    this.submitted.set(true);
    if (this.bad('patientId') || this.bad('actorId')) return;
    this.page.set(0);
    this.load();
  }

  clear(): void { this.form.reset(); this.submitted.set(false); this.page.set(0); this.load(); }
  go(n: number): void { this.page.set(n); this.load(); }
  protected short(id: string): string { return id.slice(0, 8); }

  private load(): void {
    const v = this.form.getRawValue();
    this.loading.set(true);
    this.api.search({ patientId: v.patientId.trim(), actorId: v.actorId.trim(), breakGlassOnly: v.breakGlassOnly, from: v.from, to: v.to, page: this.page() }).subscribe({
      next: (r) => {
        this.rows.set(r.items); this.totalPages.set(r.totalPages); this.total.set(r.totalItems);
        this.error.set(null); this.loading.set(false);
        void this.announcer.announce(`${r.totalItems} audit events found`);
      },
      error: (e) => { this.loading.set(false); this.error.set(problemText(e, 'Could not load the audit log.')); },
    });
  }
}
