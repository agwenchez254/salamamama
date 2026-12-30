import { CurrencyPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { PayLine, PayrollApi } from './payroll.api';

@Component({
  selector: 'ul-my-payslips',
  imports: [CurrencyPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-1">My payslips</h1>
    <p class="text-sm text-muted-foreground mb-3">A payslip appears here once your salary has been paid by the bank (or released by finance).</p>
    @if (error(); as e) { <p role="alert" class="text-risk-emergent">{{ e }}</p> }
    <ul class="space-y-3">
      @for (p of rows(); track p.id) {
        <li class="rounded-lg border border-border bg-card p-4">
          <h2 class="font-semibold">{{ p.period }}</h2>
          <dl class="mt-2 grid grid-cols-2 gap-x-6 gap-y-1 text-sm max-w-md">
            <dt>Gross pay</dt><dd class="text-right">{{ p.gross | currency: 'KES' }}</dd>
            <dt>PAYE</dt><dd class="text-right">{{ p.paye | currency: 'KES' }}</dd>
            <dt>NSSF</dt><dd class="text-right">{{ p.nssf | currency: 'KES' }}</dd>
            <dt>SHIF</dt><dd class="text-right">{{ p.shif | currency: 'KES' }}</dd>
            <dt>Affordable Housing Levy</dt><dd class="text-right">{{ p.ahl | currency: 'KES' }}</dd>
            <dt class="font-semibold">Net pay</dt><dd class="text-right font-semibold">{{ p.net | currency: 'KES' }}</dd>
          </dl>
        </li>
      } @empty { <li class="text-muted-foreground">No payslips released yet.</li> }
    </ul>
  `,
})
export class MyPayslipsPage implements OnInit {
  private readonly api = inject(PayrollApi);
  readonly rows = signal<PayLine[]>([]);
  readonly error = signal<string | null>(null);
  ngOnInit(): void {
    this.api.myPayslips().subscribe({ next: (r) => this.rows.set(r), error: (e) => this.error.set(e.status === 404 ? 'No employee record is linked to your account. Ask HR.' : 'Could not load payslips.') });
  }
}
