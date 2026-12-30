import { CurrencyPipe, DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { LiveAnnouncer } from '@angular/cdk/a11y';
import { BillingApi, Invoice, LineInput } from './billing.api';
import { FiscalBadge } from './fiscal-badge';

@Component({
  selector: 'ul-patient-invoices',
  imports: [FormsModule, RouterLink, CurrencyPipe, DatePipe, FiscalBadge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/billing" class="underline text-sm"><i class="ph ph-arrow-left align-[-2px]" aria-hidden="true"></i> Find another patient</a>
    <h1 class="text-2xl font-semibold my-3">Invoices</h1>
    <p class="text-sm text-muted-foreground mb-3">Fiscalization (KRA eTIMS) happens in the background. An outage never stops you issuing or collecting.</p>
    @if (message(); as m) { <p role="status" class="mb-2">{{ m }}</p> }
    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }

    <details class="mb-4 rounded-lg border border-border bg-card p-3">
      <summary class="cursor-pointer font-medium">New draft invoice</summary>
      <form class="mt-3 space-y-3" (ngSubmit)="create()">
        @for (l of draft(); track $index) {
          <div class="grid gap-2 sm:grid-cols-[1fr_5rem_8rem_5rem_auto] items-end">
            <label class="grid gap-1 text-sm">Description<input [name]="'d' + $index" required maxlength="300" [(ngModel)]="l.description" class="rounded-md border border-border px-2 py-1" /></label>
            <label class="grid gap-1 text-sm">Qty<input type="number" min="0.01" step="0.01" [name]="'q' + $index" [(ngModel)]="l.quantity" class="rounded-md border border-border px-2 py-1" /></label>
            <label class="grid gap-1 text-sm">Unit price<input type="number" min="0" step="0.01" [name]="'p' + $index" [(ngModel)]="l.unitPrice" class="rounded-md border border-border px-2 py-1" /></label>
            <label class="grid gap-1 text-sm">Tax %<input type="number" min="0" max="100" step="0.01" [name]="'t' + $index" [(ngModel)]="l.taxRate" class="rounded-md border border-border px-2 py-1" /></label>
            <button type="button" class="rounded-md border border-border px-2 py-1" (click)="removeLine($index)" [disabled]="draft().length === 1" [attr.aria-label]="'Remove line ' + ($index + 1)">Remove</button>
          </div>
        }
        <p class="text-xs text-muted-foreground">TODO: tax class and exemption mapping for eTIMS is unverified; confirm with finance/KRA guidance before production.</p>
        <div class="flex gap-2">
          <button type="button" class="rounded-md border border-border px-3 py-1" (click)="addLine()">Add line</button>
          <button type="submit" class="rounded-md bg-primary px-3 py-1 text-primary-foreground">Save draft</button>
        </div>
      </form>
    </details>

    <ul class="space-y-3">
      @for (inv of invoices(); track inv.id) {
        <li class="rounded-lg border border-border bg-card p-4">
          <div class="flex flex-wrap justify-between gap-2">
            <h2 class="font-semibold">{{ inv.number }} · {{ inv.status }}</h2>
            <p class="font-medium">{{ inv.total | currency: inv.currency }}</p>
          </div>
          <p class="text-sm text-muted-foreground">{{ inv.issuedAt ? 'Issued ' + (inv.issuedAt | date: 'medium') : 'Not issued' }} · tax {{ inv.taxTotal | currency: inv.currency }}</p>
          <p class="mt-1 text-sm">eTIMS: <ul-fiscal-badge [status]="inv.fiscalStatus" /></p>
          @for (d of inv.fiscalDocuments; track d.id) {
            <p class="text-xs text-muted-foreground">
              {{ d.docType }} · {{ d.status }}@if (d.etimsInvoiceNo) { · KRA no. {{ d.etimsInvoiceNo }} }@if (d.controlCode) { · code {{ d.controlCode }} }@if (d.lastError && d.status !== 'FISCALIZED') { · {{ d.lastError }} }
            </p>
          }
          <table class="mt-2 w-full text-sm">
            <caption class="sr-only">Lines of invoice {{ inv.number }}</caption>
            <thead><tr class="text-left text-muted-foreground"><th scope="col">Item</th><th scope="col">Qty</th><th scope="col">Unit</th><th scope="col" class="text-right">Total</th></tr></thead>
            <tbody>@for (l of inv.lines; track l.lineNo) {
              <tr><td>{{ l.description }}</td><td>{{ l.quantity }}</td><td>{{ l.unitPrice | currency: inv.currency }}</td><td class="text-right">{{ l.lineTotal | currency: inv.currency }}</td></tr>
            }</tbody>
          </table>

          <div class="mt-3 flex flex-wrap gap-2">
            @if (inv.status === 'DRAFT') {
              <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground" (click)="run(inv, 'issue')">Issue</button>
              <button type="button" class="rounded-md border border-border px-3 py-1" (click)="voidFor.set(voidFor() === inv.id ? null : inv.id)" [attr.aria-expanded]="voidFor() === inv.id">Void</button>
            }
            @if (inv.status === 'ISSUED') {
              <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground" (click)="run(inv, 'pay')">Mark paid</button>
            }
            @if (inv.status === 'ISSUED' || inv.status === 'PAID') {
              <button type="button" class="rounded-md border border-border px-3 py-1" (click)="creditFor.set(creditFor() === inv.id ? null : inv.id)" [attr.aria-expanded]="creditFor() === inv.id">Credit note</button>
            }
          </div>
          @if (voidFor() === inv.id) {
            <form class="mt-3 flex flex-wrap items-end gap-2" (ngSubmit)="voidIt(inv)">
              <label class="grid gap-1 text-sm grow">Reason for voiding<input name="vr" required minlength="5" maxlength="500" [(ngModel)]="voidReason" class="rounded-md border border-border px-2 py-1" /></label>
              <button type="submit" class="rounded-md bg-primary px-3 py-1 text-primary-foreground">Void draft</button>
            </form>
          }
          @if (creditFor() === inv.id) {
            <form class="mt-3 flex flex-wrap items-end gap-2" (ngSubmit)="credit(inv)">
              <label class="grid gap-1 text-sm">Amount<input type="number" min="0.01" step="0.01" name="a" required [(ngModel)]="creditAmount" class="rounded-md border border-border px-2 py-1 w-32" /></label>
              <label class="grid gap-1 text-sm grow">Reason<input name="r" required minlength="5" maxlength="500" [(ngModel)]="creditReason" class="rounded-md border border-border px-2 py-1" /></label>
              <button type="submit" class="rounded-md bg-primary px-3 py-1 text-primary-foreground">Issue credit note</button>
            </form>
          }
        </li>
      } @empty { <li class="text-muted-foreground">No invoices for this patient.</li> }
    </ul>
  `,
})
export class PatientInvoicesPage implements OnInit {
  private readonly api = inject(BillingApi);
  private readonly announcer = inject(LiveAnnouncer);
  readonly patientId = input.required<string>();
  readonly invoices = signal<Invoice[]>([]);
  readonly draft = signal<LineInput[]>([this.blankLine()]);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly creditFor = signal<string | null>(null);
  readonly voidFor = signal<string | null>(null);
  voidReason = '';
  creditAmount: number | null = null;
  creditReason = '';
  /** One idempotency key per user intent: a double-click or retry cannot create two invoices/credit notes. */
  private draftKey = crypto.randomUUID();
  private creditKey = crypto.randomUUID();

  ngOnInit(): void { this.load(); }
  private blankLine(): LineInput { return { description: '', quantity: 1, unitPrice: 0, taxClass: 'B', taxRate: 0 }; }
  addLine(): void { this.draft.update((d) => [...d, this.blankLine()]); }
  removeLine(i: number): void { this.draft.update((d) => d.filter((_, j) => j !== i)); }

  load(): void {
    this.api.invoices(this.patientId()).subscribe({ next: (r) => this.invoices.set(r), error: (e) => this.fail(e, 'Could not load invoices.') });
  }

  create(): void {
    const lines = this.draft();
    if (lines.some((l) => !l.description.trim() || !(l.quantity > 0))) { this.error.set('Every line needs a description and a quantity above zero.'); return; }
    this.api.createDraft(this.patientId(), lines, this.draftKey).subscribe({
      next: () => { this.draftKey = crypto.randomUUID(); this.draft.set([this.blankLine()]); this.ok('Draft saved.'); this.load(); },
      error: (e) => this.fail(e, 'Could not save the draft.'),
    });
  }

  run(inv: Invoice, action: 'issue' | 'pay'): void {
    (action === 'issue' ? this.api.issue(inv.id) : this.api.pay(inv.id)).subscribe({
      next: () => { this.ok(action === 'issue' ? 'Invoice issued. Fiscalization continues in the background.' : 'Marked as paid.'); this.load(); },
      error: (e) => this.fail(e, 'Action failed.'),
    });
  }

  voidIt(inv: Invoice): void {
    if (this.voidReason.trim().length < 5) { this.error.set('Give a reason of at least 5 characters.'); return; }
    this.api.voidDraft(inv.id, this.voidReason.trim()).subscribe({
      next: () => { this.voidFor.set(null); this.voidReason = ''; this.ok('Draft voided.'); this.load(); },
      error: (e) => this.fail(e, 'Could not void.'),
    });
  }

  credit(inv: Invoice): void {
    if (!this.creditAmount || this.creditAmount <= 0 || this.creditReason.trim().length < 5) { this.error.set('Enter an amount and a reason of at least 5 characters.'); return; }
    this.api.creditNote(inv.id, this.creditAmount, this.creditReason.trim(), this.creditKey).subscribe({
      next: () => { this.creditKey = crypto.randomUUID(); this.creditFor.set(null); this.creditAmount = null; this.creditReason = ''; this.ok('Credit note issued.'); this.load(); },
      error: (e) => this.fail(e, 'Could not issue the credit note.'),
    });
  }

  private ok(m: string): void { this.error.set(null); this.message.set(m); void this.announcer.announce(m); }
  private fail(e: { status?: number; error?: { detail?: string } }, fallback: string): void {
    this.message.set(null);
    this.error.set(e.status === 403 ? 'You do not have access to this action.' : e.status === 409 || e.status === 422 ? (e.error?.detail ?? fallback) : fallback);
  }
}
