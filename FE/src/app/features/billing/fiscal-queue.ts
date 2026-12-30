import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { LiveAnnouncer } from '@angular/cdk/a11y';
import { BillingApi, FiscalDoc, FiscalStatus } from './billing.api';
import { FiscalBadge } from './fiscal-badge';

const FILTERS: { label: string; statuses: FiscalStatus[] }[] = [
  { label: 'Needs attention', statuses: ['RECONCILIATION_REQUIRED', 'FAILED_RETRYABLE'] },
  { label: 'Pending', statuses: ['PENDING_FISCALIZATION'] },
  { label: 'Needs reconciliation', statuses: ['RECONCILIATION_REQUIRED'] },
  { label: 'Fiscalized', statuses: ['FISCALIZED'] },
];

/** Reconciliation console for KRA eTIMS documents. Documents carry no patient identity. */
@Component({
  selector: 'ul-fiscal-queue',
  imports: [FormsModule, DatePipe, FiscalBadge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-1">eTIMS fiscalization</h1>
    <p class="text-sm text-muted-foreground mb-3">Documents are sent to KRA in the background. Clinical and billing work never waits for this queue.</p>

    <div class="flex flex-wrap items-center gap-3 mb-3">
      <label for="f" class="text-sm font-medium">Show</label>
      <select id="f" class="rounded-md border border-border px-2 py-1" (change)="setFilter(+$any($event.target).value)">
        @for (f of filters; track $index) { <option [value]="$index">{{ f.label }}</option> }
      </select>
      <button type="button" class="rounded-md border border-border px-3 py-1" (click)="load()">Refresh</button>
      <button type="button" class="rounded-md border border-border px-3 py-1" (click)="retryNow()">Retry due documents now</button>
    </div>
    @if (message(); as m) { <p role="status" class="mb-2">{{ m }}</p> }
    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }

    <ul class="space-y-3">
      @for (d of rows(); track d.id) {
        <li class="rounded-lg border border-border bg-card p-4">
          <div class="flex flex-wrap justify-between gap-2">
            <p class="font-medium">{{ d.docType }} · <ul-fiscal-badge [status]="d.status" /></p>
            <p class="text-sm text-muted-foreground">{{ d.attempts }} attempt(s)@if (d.nextAttemptAt && d.status !== 'FISCALIZED' && d.status !== 'RECONCILIATION_REQUIRED') { · next {{ d.nextAttemptAt | date: 'shortTime' }} }</p>
          </div>
          @if (d.lastError) { <p class="text-sm mt-1">{{ d.lastError }}</p> }
          @if (d.status === 'FISCALIZED') { <p class="text-sm mt-1">KRA no. {{ d.etimsInvoiceNo }} · code {{ d.controlCode }}</p> }

          @if (d.status === 'RECONCILIATION_REQUIRED') {
            <div class="mt-3 flex flex-wrap gap-2">
              <button type="button" class="rounded-md border border-border px-3 py-1" (click)="panel.set({ id: d.id, mode: 'requeue' })">Re-queue</button>
              <button type="button" class="rounded-md border border-border px-3 py-1" (click)="panel.set({ id: d.id, mode: 'manual' })">Record KRA details manually</button>
            </div>
            @if (panel(); as p) {
              @if (p.id === d.id) {
                <form class="mt-3 grid gap-2 sm:grid-cols-2" (ngSubmit)="submit(d)">
                  @if (p.mode === 'manual') {
                    <label class="grid gap-1 text-sm">eTIMS invoice number<input name="n" required [(ngModel)]="form.invoiceNo" class="rounded-md border border-border px-2 py-1" /></label>
                    <label class="grid gap-1 text-sm">Control code<input name="c" required [(ngModel)]="form.controlCode" class="rounded-md border border-border px-2 py-1" /></label>
                    <label class="grid gap-1 text-sm">Receipt number (optional)<input name="r" [(ngModel)]="form.receiptNo" class="rounded-md border border-border px-2 py-1" /></label>
                  }
                  <label class="grid gap-1 text-sm sm:col-span-2">Reason / evidence reference<input name="why" required minlength="5" maxlength="500" [(ngModel)]="form.reason" class="rounded-md border border-border px-2 py-1" /></label>
                  <div class="sm:col-span-2 flex gap-2">
                    <button type="submit" class="rounded-md bg-primary px-3 py-1 text-primary-foreground">Confirm</button>
                    <button type="button" class="rounded-md border border-border px-3 py-1" (click)="panel.set(null)">Cancel</button>
                  </div>
                </form>
              }
            }
          }
        </li>
      } @empty { <li class="p-6 text-center text-muted-foreground">Nothing here.</li> }
    </ul>
  `,
})
export class FiscalQueuePage implements OnInit {
  private readonly api = inject(BillingApi);
  private readonly announcer = inject(LiveAnnouncer);
  protected readonly filters = FILTERS;
  readonly rows = signal<FiscalDoc[]>([]);
  readonly panel = signal<{ id: string; mode: 'requeue' | 'manual' } | null>(null);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  private filter = 0;
  form = { invoiceNo: '', controlCode: '', receiptNo: '', reason: '' };

  ngOnInit(): void { this.load(); }
  setFilter(i: number): void { this.filter = i; this.load(); }

  load(): void {
    this.api.fiscalQueue(FILTERS[this.filter].statuses, 0).subscribe({
      next: (r) => { this.rows.set(r.items); this.error.set(null); },
      error: (e) => this.error.set(e.status === 403 ? 'The eTIMS connector is not active for this facility, or your role cannot use it.' : 'Could not load the queue.'),
    });
  }

  retryNow(): void {
    this.api.retryNow().subscribe({ next: (r) => { this.say(`Attempted ${r.attempted} document(s).`); this.load(); }, error: () => this.error.set('Retry failed.') });
  }

  submit(d: FiscalDoc): void {
    const p = this.panel();
    if (!p) return;
    const call = p.mode === 'requeue'
      ? this.api.requeue(d.id, this.form.reason)
      : this.api.markFiscalized(d.id, this.form.invoiceNo, this.form.receiptNo, this.form.controlCode, this.form.reason);
    call.subscribe({
      next: () => { this.panel.set(null); this.form = { invoiceNo: '', controlCode: '', receiptNo: '', reason: '' }; this.say(p.mode === 'requeue' ? 'Re-queued.' : 'Recorded as fiscalized.'); this.load(); },
      error: (e) => this.error.set(e.status === 409 ? 'This document changed state. Reloaded.' : e.status === 422 ? 'Details or reason missing.' : 'Action failed.'),
    });
  }

  private say(m: string): void { this.message.set(m); void this.announcer.announce(m); }
}
