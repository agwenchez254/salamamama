import { CurrencyPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { LiveAnnouncer } from '@angular/cdk/a11y';
import { AuthStore } from '../../core/auth.store';
import { Batch, PayLine, PayrollApi, StatementRow } from './payroll.api';

interface Entry { status: '' | 'SETTLED' | 'FAILED'; bankRef: string; reason: string; }

/** Batch workbench: lifecycle actions are shown only when the current user's role and the batch state allow them; the server enforces both. */
@Component({
  selector: 'ul-batch-detail',
  imports: [FormsModule, RouterLink, CurrencyPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/payroll" class="underline text-sm"><i class="ph ph-arrow-left align-[-2px]" aria-hidden="true"></i> All batches</a>
    @if (error(); as e) { <p role="alert" class="mt-2 text-risk-emergent">{{ e }}</p> }
    @if (message(); as m) { <p role="status" class="mt-2">{{ m }}</p> }

    @if (batch(); as b) {
      <header class="my-3">
        <h1 class="text-2xl font-semibold">Payroll {{ b.period }} {{ b.parentBatchId ? '(retry batch)' : '' }}</h1>
        <p>Status: <strong>{{ b.status }}</strong> · gross {{ b.totalGross | currency: 'KES' }} · net {{ b.totalNet | currency: 'KES' }}</p>
        @if (b.bankFileSha256) { <p class="text-xs text-muted-foreground break-all">Bank file SHA-256: {{ b.bankFileSha256 }}</p> }
        @if (b.rejectedReason) { <p class="text-sm text-risk-urgent"><i class="ph-fill ph-warning align-[-2px]" aria-hidden="true"></i> Returned: {{ b.rejectedReason }}</p> }
        @if (isMaker()) { <p class="text-sm text-muted-foreground">You prepared this batch, so someone else must approve it.</p> }
      </header>

      <div class="flex flex-wrap gap-2 mb-4">
        @if (can('PAYROLL_PREPARER') && isMaker()) {
          @if (b.status === 'DRAFT') { <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground" (click)="step('lock')">Lock &amp; generate bank file</button> }
          @if (b.status === 'LOCKED') { <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground" (click)="step('submit')">Submit for approval</button> }
        }
        @if (b.bankFileSha256) { <button type="button" class="rounded-md border border-border px-3 py-1" (click)="download()">Download bank file</button> }
        @if (b.status === 'PENDING_APPROVAL' && can('FINANCE_APPROVER')) {
          <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground disabled:opacity-50" [disabled]="isMaker()" (click)="step('approve')">Approve</button>
          <button type="button" class="rounded-md border border-border px-3 py-1 disabled:opacity-50" [disabled]="isMaker()" (click)="rejecting.set(!rejecting())">Return to draft</button>
        }
        @if (b.status === 'SIGNED_APPROVED' && (can('PAYROLL_PREPARER') || can('FINANCE_APPROVER'))) {
          <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground" (click)="step('send')">Mark as sent to bank</button>
        }
        @if ((b.status === 'PARTIALLY_DISBURSED' || b.status === 'FAILED') && can('PAYROLL_PREPARER')) {
          <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground" (click)="retry()">Create retry batch for failed lines</button>
        }
      </div>

      @if (rejecting()) {
        <form class="mb-4 flex flex-wrap items-end gap-2" (ngSubmit)="reject()">
          <label class="grid gap-1 text-sm grow">Reason<input name="rr" required minlength="5" [(ngModel)]="rejectReason" class="rounded-md border border-border px-2 py-1" /></label>
          <button type="submit" class="rounded-md bg-primary px-3 py-1 text-primary-foreground">Return</button>
        </form>
      }

      <div class="overflow-x-auto rounded-lg border border-border bg-card">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Payroll lines</caption>
          <thead class="bg-muted"><tr>
            <th scope="col" class="p-2">Employee</th><th scope="col" class="p-2">Gross</th><th scope="col" class="p-2">PAYE</th><th scope="col" class="p-2">NSSF</th>
            <th scope="col" class="p-2">SHIF</th><th scope="col" class="p-2">AHL</th><th scope="col" class="p-2">Net</th><th scope="col" class="p-2">Bank</th><th scope="col" class="p-2">Payslip</th>
          </tr></thead>
          <tbody>
            @for (l of b.lines; track l.id) {
              <tr class="border-t border-border align-top">
                <th scope="row" class="p-2 font-normal">{{ l.employeeNo }}<br /><span class="text-muted-foreground">{{ l.fullName }}</span></th>
                <td class="p-2">{{ l.gross | currency: 'KES' }}</td><td class="p-2">{{ l.paye | currency: 'KES' }}</td><td class="p-2">{{ l.nssf | currency: 'KES' }}</td>
                <td class="p-2">{{ l.shif | currency: 'KES' }}</td><td class="p-2">{{ l.ahl | currency: 'KES' }}</td><td class="p-2 font-medium">{{ l.net | currency: 'KES' }}</td>
                <td class="p-2">
                  <span [class]="l.bankStatus === 'FAILED' ? 'text-risk-emergent' : l.bankStatus === 'SETTLED' ? 'text-risk-routine' : ''">
                    <i class="ph-fill align-[-2px]" [class]="l.bankStatus === 'SETTLED' ? 'ph-check-circle' : l.bankStatus === 'FAILED' ? 'ph-warning' : 'ph-clock'" aria-hidden="true"></i> {{ l.bankStatus }}</span>
                  @if (l.failureReason) { <br /><span class="text-xs">{{ l.failureReason }}</span> }
                  @if (l.retriedInBatch) { <br /><a class="text-xs underline" [routerLink]="['/payroll/batches', l.retriedInBatch]">retried</a> }
                  @if (awaitingBank() && l.bankStatus === 'PENDING') {
                    <div class="mt-1 grid gap-1">
                      <label class="sr-only" [for]="'s' + l.id">Bank result for {{ l.employeeNo }}</label>
                      <select [id]="'s' + l.id" class="rounded border border-border px-1" [ngModel]="entry(l).status" (ngModelChange)="setEntry(l, 'status', $event)">
                        <option value="">Awaiting</option><option value="SETTLED">Settled</option><option value="FAILED">Failed</option></select>
                      @if (entry(l).status) {
                        <input class="rounded border border-border px-1" placeholder="Bank ref" aria-label="Bank reference" [ngModel]="entry(l).bankRef" (ngModelChange)="setEntry(l, 'bankRef', $event)" />
                      }
                      @if (entry(l).status === 'FAILED') {
                        <input class="rounded border border-border px-1" placeholder="Failure reason" aria-label="Failure reason" [ngModel]="entry(l).reason" (ngModelChange)="setEntry(l, 'reason', $event)" />
                      }
                    </div>
                  }
                  @if (l.bankStatus === 'FAILED' && !l.retriedInBatch && can('PAYROLL_PREPARER')) {
                    <button type="button" class="mt-1 underline text-xs" (click)="fixing.set(fixing() === l.id ? null : l.id)">Fix bank details</button>
                    @if (fixing() === l.id) {
                      <form class="mt-1 grid gap-1" (ngSubmit)="fix(l)">
                        <input class="rounded border border-border px-1" name="bc" required placeholder="Bank code" aria-label="Bank code" [(ngModel)]="fixCode" />
                        <input class="rounded border border-border px-1" name="ba" required placeholder="Account number" aria-label="Account number" [(ngModel)]="fixAccount" autocomplete="off" />
                        <button type="submit" class="rounded bg-primary px-2 text-primary-foreground">Save</button>
                      </form>
                    }
                  }
                </td>
                <td class="p-2">
                  @if (l.payslipReleased) { Released }
                  @else if (l.bankStatus === 'SETTLED') { <button type="button" class="underline" (click)="release(l)">Release</button> }
                  @else if (can('FINANCE_APPROVER')) { <button type="button" class="underline text-xs" (click)="overrideFor.set(overrideFor() === l.id ? null : l.id)">Override…</button>
                    @if (overrideFor() === l.id) {
                      <form class="mt-1 grid gap-1" (ngSubmit)="override(l)">
                        <input class="rounded border border-border px-1" name="or" required minlength="10" placeholder="Reason (audited)" aria-label="Override reason" [(ngModel)]="overrideReason" />
                        <button type="submit" class="rounded bg-primary px-2 text-primary-foreground">Release anyway</button>
                      </form>
                    } }
                  @else { <span class="text-muted-foreground">After settlement</span> }
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>

      @if (awaitingBank()) {
        <div class="mt-3">
          <button type="button" class="rounded-md bg-primary px-4 py-2 text-primary-foreground" (click)="submitStatement()">Submit bank results</button>
          <p class="text-xs text-muted-foreground mt-1">Results are entered by hand for now. TODO: import the bank statement file. Re-submitting the same bank reference is harmless.</p>
        </div>
      }
    }
  `,
})
export class BatchDetailPage {
  private readonly api = inject(PayrollApi);
  private readonly auth = inject(AuthStore);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly router = inject(Router);
  readonly id = input.required<string>();
  readonly batch = signal<Batch | null>(null);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly rejecting = signal(false);
  readonly fixing = signal<string | null>(null);
  readonly overrideFor = signal<string | null>(null);
  readonly entries = signal<Record<string, Entry>>({});
  protected readonly isMaker = computed(() => this.batch()?.preparedBy === this.auth.user()?.id);
  protected readonly awaitingBank = computed(() => ['SENT_TO_BANK_AWAITING_DISBURSEMENT', 'PARTIALLY_DISBURSED', 'FAILED'].includes(this.batch()?.status ?? ''));
  rejectReason = ''; fixCode = ''; fixAccount = ''; overrideReason = '';
  private retryKey = crypto.randomUUID();

  can(role: 'PAYROLL_PREPARER' | 'FINANCE_APPROVER'): boolean { return this.auth.hasAnyRole(role); }
  constructor() { effect(() => { this.id(); this.entries.set({}); this.message.set(null); this.load(); }); }
  load(): void { this.api.batch(this.id()).subscribe({ next: (b) => this.batch.set(b), error: () => this.error.set('Could not load the batch.') }); }

  entry(l: PayLine): Entry { return this.entries()[l.id] ?? { status: '', bankRef: '', reason: '' }; }
  setEntry(l: PayLine, k: keyof Entry, v: string): void { this.entries.update((m) => ({ ...m, [l.id]: { ...this.entry(l), [k]: v } as Entry })); }

  step(a: 'lock' | 'submit' | 'approve' | 'send'): void {
    this.api.step(this.id(), a).subscribe({ next: () => { this.done(`Batch ${a} done.`); this.load(); }, error: (e) => this.fail(e) });
  }
  reject(): void { this.api.reject(this.id(), this.rejectReason).subscribe({ next: () => { this.rejecting.set(false); this.rejectReason = ''; this.done('Returned to draft.'); this.load(); }, error: (e) => this.fail(e) }); }
  download(): void {
    this.api.bankFile(this.id()).subscribe((blob) => { const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = `payroll-${this.batch()?.period}.csv`; a.click(); URL.revokeObjectURL(a.href); });
  }

  submitStatement(): void {
    const rows: StatementRow[] = [];
    for (const l of this.batch()?.lines ?? []) {
      const e = this.entry(l);
      if (!e.status) continue;
      if (!e.bankRef.trim()) { this.error.set(`Enter a bank reference for ${l.employeeNo}.`); return; }
      if (e.status === 'FAILED' && !e.reason.trim()) { this.error.set(`Enter a failure reason for ${l.employeeNo}.`); return; }
      rows.push({ bankRef: e.bankRef.trim(), lineId: l.id, status: e.status, reason: e.reason.trim() || undefined });
    }
    if (!rows.length) { this.error.set('Choose a result for at least one line.'); return; }
    this.api.ingest(this.id(), rows).subscribe({ next: (b) => { this.batch.set(b); this.entries.set({}); this.done('Bank results recorded.'); }, error: (e) => this.fail(e) });
  }

  retry(): void {
    this.api.retry(this.id(), this.retryKey).subscribe({ next: (b) => { this.retryKey = crypto.randomUUID(); this.done('Retry batch created. It needs its own approval.'); void this.router.navigate(['/payroll/batches', b.id]); }, error: (e) => this.fail(e) });
  }
  fix(l: PayLine): void { this.api.fixBank(l.id, this.fixCode, this.fixAccount).subscribe({ next: () => { this.fixing.set(null); this.fixCode = this.fixAccount = ''; this.done('Bank details updated.'); this.load(); }, error: (e) => this.fail(e) }); }
  release(l: PayLine): void { this.api.release(l.id).subscribe({ next: () => { this.done('Payslip released.'); this.load(); }, error: (e) => this.fail(e) }); }
  override(l: PayLine): void { this.api.release(l.id, this.overrideReason).subscribe({ next: () => { this.overrideFor.set(null); this.overrideReason = ''; this.done('Payslip released by override (audited).'); this.load(); }, error: (e) => this.fail(e) }); }

  private done(m: string): void { this.error.set(null); this.message.set(m); void this.announcer.announce(m); }
  private fail(e: { status?: number; error?: { detail?: string } }): void {
    this.message.set(null);
    this.error.set(e.status === 403 ? (e.error?.detail ?? 'Not allowed for your role.') : e.error?.detail ?? 'The action failed.');
  }
}
