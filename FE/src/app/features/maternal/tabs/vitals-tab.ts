import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Escalation, MaternalApi } from '../maternal.api';
import { sev } from '../severity';

/** Records a blood-pressure reading. The server evaluates red-flag rules and returns any escalation, which we show immediately. */
@Component({
  selector: 'ul-vitals-tab',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form class="flex flex-wrap items-end gap-3" (ngSubmit)="save()">
      <label class="grid gap-1 text-sm">Systolic (mmHg)<input type="number" name="s" min="40" max="300" required [(ngModel)]="systolic" class="rounded-md border border-border px-3 py-2 w-32" /></label>
      <label class="grid gap-1 text-sm">Diastolic (mmHg)<input type="number" name="d" min="20" max="200" required [(ngModel)]="diastolic" class="rounded-md border border-border px-3 py-2 w-32" /></label>
      <button type="submit" class="rounded-md bg-primary px-4 py-2 text-primary-foreground">Record</button>
    </form>
    @if (error(); as e) { <p role="alert" class="mt-3 text-risk-emergent">{{ e }}</p> }
    @if (saved()) { <p role="status" class="mt-3">Reading recorded.</p> }
    @for (e of alerts(); track e.id) {
      <div role="alert" class="mt-3 rounded-lg border-2 border-current p-3" [class]="sev(e.severity).cls">
        <p class="font-semibold"><i class="ph-fill align-[-2px]" [class]="sev(e.severity).icon" aria-hidden="true"></i> {{ sev(e.severity).label }} alert raised</p>
        <p>{{ e.reason }}</p>
        <p class="text-sm">Decision support only. Review the patient and act according to your protocol.</p>
      </div>
    }
  `,
})
export class VitalsTab {
  private readonly api = inject(MaternalApi);
  readonly patientId = input.required<string>();
  readonly episodeId = input.required<string>();
  readonly changed = output<void>();
  protected readonly sev = sev;
  systolic: number | null = null;
  diastolic: number | null = null;
  readonly alerts = signal<Escalation[]>([]);
  readonly saved = signal(false);
  readonly error = signal<string | null>(null);

  save(): void {
    this.saved.set(false);
    this.alerts.set([]);
    if (!this.systolic || !this.diastolic) { this.error.set('Enter both values.'); return; }
    if (this.diastolic >= this.systolic) { this.error.set('Diastolic should be lower than systolic. Please recheck the reading.'); return; }
    this.error.set(null);
    this.api.bloodPressure(this.patientId(), { episodeId: this.episodeId(), systolic: this.systolic, diastolic: this.diastolic, source: 'MANUAL' }).subscribe({
      next: (r) => { this.saved.set(true); this.alerts.set(r.escalations); this.systolic = this.diastolic = null; this.changed.emit(); },
      error: (e) => this.error.set(e.status === 400 || e.status === 422 ? 'Reading rejected as out of range.' : 'Could not record the reading.'),
    });
  }
}
