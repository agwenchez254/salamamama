import { ChangeDetectionStrategy, Component, inject, input, OnInit, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AncVisit, MaternalApi } from '../maternal.api';
import { gestation } from '../severity';

interface AncForm {
  fundalHeightCm?: number | null; fetalHeartRate?: number | null; fetalMovement?: string; presentation?: string;
  systolic?: number | null; diastolic?: number | null; notes?: string;
}

@Component({
  selector: 'ul-anc-tab',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (message(); as m) { <p role="status" class="mb-2">{{ m }}</p> }
    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }
    <ul class="space-y-2">
      @for (v of visits(); track v.id) {
        <li class="rounded-lg border border-border bg-card p-3">
          <div class="flex justify-between">
            <p class="font-medium">Visit {{ v.visitNumber }} · due {{ v.scheduledDate }}</p>
            <p class="text-sm">{{ v.status }}</p>
          </div>
          @if (v.status === 'COMPLETED') {
            <p class="text-sm text-muted-foreground">
              @if (v.gestationalDays !== null) { {{ gest(v.gestationalDays) }} · }
              Fundal height {{ v.fundalHeightCm ?? '—' }} cm · FHR {{ v.fetalHeartRate ?? '—' }} · movement {{ v.fetalMovement ?? '—' }} · {{ v.presentation ?? '—' }}
            </p>
          } @else if (open() === v.id) {
            <form class="mt-3 grid gap-3 sm:grid-cols-2" (ngSubmit)="save(v)">
              <label class="grid gap-1 text-sm">Fundal height (cm)<input type="number" step="0.5" min="0" max="60" name="fh" [(ngModel)]="form.fundalHeightCm" class="rounded-md border border-border px-2 py-1" /></label>
              <label class="grid gap-1 text-sm">Fetal heart rate (bpm)<input type="number" min="0" max="300" name="fhr" [(ngModel)]="form.fetalHeartRate" class="rounded-md border border-border px-2 py-1" /></label>
              <label class="grid gap-1 text-sm">Fetal movement
                <select name="fm" [(ngModel)]="form.fetalMovement" class="rounded-md border border-border px-2 py-1">
                  <option value="NORMAL">Normal</option><option value="REDUCED">Reduced</option><option value="ABSENT">Absent</option><option value="NOT_YET_FELT">Not yet felt</option>
                </select></label>
              <label class="grid gap-1 text-sm">Presentation
                <select name="pr" [(ngModel)]="form.presentation" class="rounded-md border border-border px-2 py-1">
                  <option value="NOT_ASSESSED">Not assessed</option><option value="CEPHALIC">Cephalic</option><option value="BREECH">Breech</option><option value="TRANSVERSE">Transverse</option>
                </select></label>
              <label class="grid gap-1 text-sm">Systolic<input type="number" min="40" max="300" name="sy" [(ngModel)]="form.systolic" class="rounded-md border border-border px-2 py-1" /></label>
              <label class="grid gap-1 text-sm">Diastolic<input type="number" min="20" max="200" name="di" [(ngModel)]="form.diastolic" class="rounded-md border border-border px-2 py-1" /></label>
              <label class="grid gap-1 text-sm sm:col-span-2">Notes<textarea name="nt" rows="2" maxlength="2000" [(ngModel)]="form.notes" class="rounded-md border border-border px-2 py-1"></textarea></label>
              <div class="sm:col-span-2 flex gap-2">
                <button type="submit" class="rounded-md bg-primary px-3 py-1 text-primary-foreground">Save visit</button>
                <button type="button" class="rounded-md border border-border px-3 py-1" (click)="open.set(null)">Cancel</button>
              </div>
            </form>
          } @else if (v.status === 'SCHEDULED' || v.status === 'MISSED') {
            <button type="button" class="mt-2 rounded-md border border-border px-3 py-1" (click)="start(v)">{{ v.status === 'MISSED' ? 'Record late visit' : 'Record visit' }}</button>
          }
        </li>
      } @empty { <li class="text-muted-foreground">No visits scheduled.</li> }
    </ul>
  `,
})
export class AncTab implements OnInit {
  private readonly api = inject(MaternalApi);
  readonly episodeId = input.required<string>();
  readonly changed = output<void>();
  protected readonly gest = gestation;
  readonly visits = signal<AncVisit[]>([]);
  readonly open = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  form: AncForm = {};

  ngOnInit(): void { this.load(); }
  load(): void { this.api.ancVisits(this.episodeId()).subscribe({ next: (r) => this.visits.set(r), error: () => this.error.set('Could not load visits.') }); }

  start(v: AncVisit): void { this.form = { fetalMovement: 'NORMAL', presentation: 'NOT_ASSESSED' }; this.open.set(v.id); this.message.set(null); }

  save(v: AncVisit): void {
    // Drop blanks so the server sees "not measured" rather than 0.
    const body = Object.fromEntries(Object.entries(this.form).filter(([, x]) => x !== null && x !== '' && x !== undefined));
    this.api.completeAnc(this.episodeId(), v.id, body).subscribe({
      next: () => { this.open.set(null); this.error.set(null); this.message.set('Visit saved. Check the timeline for any alerts raised.'); this.load(); this.changed.emit(); },
      error: (e) => this.error.set(e.status === 422 || e.status === 400 ? 'Some values are out of range. Please check and try again.' : 'Could not save the visit.'),
    });
  }
}
