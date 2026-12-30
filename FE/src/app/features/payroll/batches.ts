import { CurrencyPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthStore } from '../../core/auth.store';
import { Batch, PayrollApi, RuleSet } from './payroll.api';

@Component({
  selector: 'ul-payroll-batches',
  imports: [FormsModule, RouterLink, CurrencyPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-3">Payroll</h1>
    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }

    <section aria-labelledby="rs" class="mb-6 rounded-lg border border-border bg-card p-4">
      <h2 id="rs" class="font-semibold mb-1">Statutory rule sets</h2>
      <p class="text-sm text-muted-foreground mb-2">PAYE, NSSF, SHIF and housing-levy parameters. A batch can only use a rule set that a finance approver has verified against current notices.</p>
      <ul class="space-y-2">
        @for (r of rules(); track r.id) {
          <li class="flex flex-wrap items-center justify-between gap-2">
            <span>{{ r.code }} · effective {{ r.effectiveFrom }} ·
              @if (r.verified) { <span class="text-risk-routine"><i class="ph-fill ph-check-circle align-[-2px]" aria-hidden="true"></i> Verified</span> } @else { <span class="text-risk-elevated"><i class="ph-fill ph-warning-diamond align-[-2px]" aria-hidden="true"></i> Not verified</span> }</span>
            @if (!r.verified && auth.hasAnyRole('FINANCE_APPROVER')) {
              <form class="flex gap-2" (ngSubmit)="attest(r)">
                <label class="sr-only" [for]="'ev' + r.id">Evidence of verification</label>
                <input [id]="'ev' + r.id" name="ev" required minlength="10" placeholder="Notices checked (min 10 chars)" [(ngModel)]="evidence" class="rounded-md border border-border px-2 py-1 w-72" />
                <button type="submit" class="rounded-md bg-primary px-3 py-1 text-primary-foreground">Verify</button>
              </form>
            }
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
        <thead class="bg-muted"><tr><th scope="col" class="p-3">Period</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Type</th><th scope="col" class="p-3">Net total</th><th scope="col" class="p-3"><span class="sr-only">Open</span></th></tr></thead>
        <tbody>
          @for (b of batches(); track b.id) {
            <tr class="border-t border-border">
              <th scope="row" class="p-3 font-normal">{{ b.period }}</th><td class="p-3">{{ b.status }}</td>
              <td class="p-3">{{ b.parentBatchId ? 'Retry' : 'Original' }}</td><td class="p-3">{{ b.totalNet | currency: 'KES' }}</td>
              <td class="p-3"><a [routerLink]="['/payroll/batches', b.id]" class="underline">Open</a></td>
            </tr>
          } @empty { <tr><td colspan="5" class="p-6 text-center text-muted-foreground">No batches yet.</td></tr> }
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
  evidence = '';
  private key = crypto.randomUUID();

  ngOnInit(): void { this.load(); }

  load(): void {
    this.api.ruleSets().subscribe({ next: (r) => this.rules.set(r), error: () => this.error.set('Could not load rule sets.') });
    this.api.batches().subscribe({ next: (r) => this.batches.set(r), error: (e) => this.error.set(e.status === 403 ? 'The HR & Payroll add-on is not active, or your role cannot view payroll.' : 'Could not load batches.') });
  }

  attest(r: RuleSet): void {
    this.api.attest(r.id, this.evidence).subscribe({ next: () => { this.evidence = ''; this.error.set(null); this.load(); }, error: () => this.error.set('Could not verify the rule set.') });
  }

  create(): void {
    if (!this.period) return;
    this.api.create(this.period, this.key).subscribe({
      next: (b) => { this.key = crypto.randomUUID(); void this.router.navigate(['/payroll/batches', b.id]); },
      error: (e) => this.error.set(e.status === 422 ? 'No verified rule set yet (a finance approver must verify one) or no payable employees.' : e.status === 409 ? 'A batch already exists for this month.' : 'Could not create the batch.'),
    });
  }
}
