import { CurrencyPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthStore } from '../../core/auth.store';
import { Batch, PayrollApi, RuleSet } from './payroll.api';

@Component({
  selector: 'ul-payroll-batches',
  imports: [FormsModule, CurrencyPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-3">Payroll</h1>
    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }

    <section aria-labelledby="rs" class="mb-6 rounded-lg border border-border bg-card p-4">
      <h2 id="rs" class="font-semibold mb-1">Statutory rule sets</h2>
      <p class="text-sm text-muted-foreground mb-2">PAYE, NSSF, SHIF and housing-levy parameters. A batch can only use a rule set that the platform administrator has verified against current notices.</p>
      <ul class="space-y-2">
        @for (r of rules(); track r.id) {
          <li class="flex flex-wrap items-center justify-between gap-2">
            <span>{{ r.code }} · effective {{ r.effectiveFrom }} ·
              @if (r.verified) { <span class="text-risk-routine"><i class="ph-fill ph-check-circle align-[-2px]" aria-hidden="true"></i> Verified</span> } @else { <span class="text-risk-elevated"><i class="ph-fill ph-warning-diamond align-[-2px]" aria-hidden="true"></i> Not verified</span> }</span>
            @if (!r.verified) { <span class="text-muted-foreground">Waiting for the platform administrator to verify it.</span> }
          </li>
        }
      </ul>
    </section>

    @if (auth.hasAnyRole('PAYROLL_PREPARER')) {
      <form class="mb-6 flex flex-wrap items-end gap-2" (ngSubmit)="create()">
        <label class="grid gap-1 text-sm">New batch for month<input type="month" name="pm" required [(ngModel)]="period" class="rounded-md border border-border px-3 py-2" /></label>
        <button type="submit" class="rounded-md bg-primary px-4 py-2 text-primary-foreground">Create batch</button>
      </form>
    }

    <div class="overflow-x-auto rounded-lg border border-border bg-card">
      <table class="w-full text-left text-sm">
        <caption class="sr-only">Payroll batches</caption>
        <thead class="bg-muted"><tr><th scope="col" class="p-3">Period</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Type</th><th scope="col" class="p-3">Net total</th></tr></thead>
        <tbody>
          @for (b of batches(); track b.id) {
            <tr class="clickable border-t border-border" tabindex="0" role="link" [attr.aria-label]="'Open batch ' + b.period"
                (click)="openBatch(b.id)" (keydown.enter)="openBatch(b.id)">
              <th scope="row" class="p-3 font-normal">{{ b.period }}</th><td class="p-3">{{ b.status }}</td>
              <td class="p-3">{{ b.parentBatchId ? 'Retry' : 'Original' }}</td><td class="p-3">{{ b.totalNet | currency: 'KES' }}</td>
            </tr>
          } @empty { <tr><td colspan="4" class="p-6 text-center text-muted-foreground">No batches yet.</td></tr> }
        </tbody>
      </table>
    </div>
  `,
})
export class PayrollBatchesPage implements OnInit {
  private readonly api = inject(PayrollApi);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthStore);
  readonly rules = signal<RuleSet[]>([]);
  readonly batches = signal<Batch[]>([]);
  readonly error = signal<string | null>(null);
  period = '';
  private key = crypto.randomUUID();

  protected openBatch(id: string): void { void this.router.navigate(['/payroll/batches', id]); }

  ngOnInit(): void { this.load(); }

  load(): void {
    this.api.ruleSets().subscribe({ next: (r) => this.rules.set(r), error: () => this.error.set('Could not load rule sets.') });
    this.api.batches().subscribe({ next: (r) => this.batches.set(r), error: (e) => this.error.set(e.status === 403 ? 'The HR & Payroll add-on is not active, or your role cannot view payroll.' : 'Could not load batches.') });
  }

  create(): void {
    if (!this.period) return;
    this.api.create(this.period, this.key).subscribe({
      next: (b) => { this.key = crypto.randomUUID(); void this.router.navigate(['/payroll/batches', b.id]); },
      error: (e) => this.error.set(e.status === 422 ? 'No verified rule set yet (the platform administrator must verify one) or no payable employees.' : e.status === 409 ? 'A batch already exists for this month.' : 'Could not create the batch.'),
    });
  }
}
