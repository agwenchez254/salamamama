import { LiveAnnouncer } from '@angular/cdk/a11y';
import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { problemText } from '../../patients/patients.api';
import { DeliveryBody, MaternalApi, NewbornBody } from '../maternal.api';

const MODES = [
  { v: 'SVD', l: 'Normal vaginal birth' },
  { v: 'ASSISTED_VAGINAL', l: 'Assisted vaginal birth' },
  { v: 'CS_ELECTIVE', l: 'Planned caesarean' },
  { v: 'CS_EMERGENCY', l: 'Emergency caesarean' },
];
const pad = (n: number) => String(n).padStart(2, '0');
const nowLocal = () => { const d = new Date(); return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`; };
const num = (v: number | null | '') => (v === null || v === '' ? null : Number(v));

/**
 * Records a delivery. Saving moves the pregnancy to "delivered", registers each live newborn as their own patient with a starter vaccine
 * schedule, and creates the postpartum visit schedule, so the form says so before the clinician commits.
 */
@Component({
  selector: 'ul-delivery-form',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form [formGroup]="form" (ngSubmit)="save()" class="surface grid gap-4 p-5 md:grid-cols-2" novalidate aria-labelledby="dlv-h">
      <div class="md:col-span-2">
        <h2 id="dlv-h" class="text-sm font-medium">Record delivery</h2>
        <p class="mt-1 text-sm text-muted-foreground">Saving registers each live baby as a new patient with a starter vaccine schedule, and creates the mother's postpartum visits. It cannot be repeated for this pregnancy.</p>
      </div>

      <div class="grid gap-2"><label for="dl-at" class="font-medium">Date and time of birth</label>
        <input id="dl-at" type="datetime-local" formControlName="deliveredAt" [attr.aria-invalid]="atInvalid()" aria-describedby="dl-at-e" />
        @if (atInvalid()) { <p id="dl-at-e" class="text-xs text-risk-emergent">Enter a date and time that is not in the future.</p> }</div>
      <div class="grid gap-2"><label for="dl-mode" class="font-medium">Mode of delivery</label>
        <select id="dl-mode" formControlName="mode">@for (m of modes; track m.v) { <option [value]="m.v">{{ m.l }}</option> }</select></div>
      <fieldset class="grid gap-2"><legend class="mb-1 text-[.8125rem] font-medium">Outcome</legend>
        <div class="flex gap-5 text-sm">
          <label class="flex items-center gap-2"><input type="radio" formControlName="outcome" value="LIVE_BIRTH" /> Live birth</label>
          <label class="flex items-center gap-2"><input type="radio" formControlName="outcome" value="STILLBIRTH" /> Stillbirth</label>
        </div></fieldset>
      <div class="grid gap-2"><label for="dl-bl" class="font-medium">Blood loss (ml) <span class="font-normal text-muted-foreground">(optional)</span></label>
        <input id="dl-bl" type="number" min="0" max="10000" formControlName="bloodLossMl" /></div>
      <div class="grid gap-2 md:col-span-2"><label for="dl-c" class="font-medium">Complications <span class="font-normal text-muted-foreground">(optional)</span></label>
        <textarea id="dl-c" rows="2" maxlength="2000" formControlName="complications"></textarea></div>

      @if (live()) {
        <div class="grid gap-3 md:col-span-2">
          <h3 class="text-sm font-medium">Newborn{{ babies.length > 1 ? 's' : '' }}</h3>
          @for (b of babies.controls; track $index; let i = $index) {
            <fieldset [formGroup]="b" class="grid gap-3 rounded-lg border border-border p-4 sm:grid-cols-2 lg:grid-cols-4">
              <legend class="px-1 text-sm font-medium">Baby {{ i + 1 }}</legend>
              <div class="grid gap-2"><label [for]="'nb-sex-' + i" class="font-medium">Sex</label>
                <select [id]="'nb-sex-' + i" formControlName="sex"><option value="female">Female</option><option value="male">Male</option><option value="unknown">Not recorded</option></select></div>
              <div class="grid gap-2"><label [for]="'nb-w-' + i" class="font-medium">Birth weight (g)</label><input [id]="'nb-w-' + i" type="number" min="200" max="7000" formControlName="birthWeightG" /></div>
              <div class="grid gap-2"><label [for]="'nb-a1-' + i" class="font-medium">Apgar at 1 min</label><input [id]="'nb-a1-' + i" type="number" min="0" max="10" formControlName="apgar1" /></div>
              <div class="grid gap-2"><label [for]="'nb-a5-' + i" class="font-medium">Apgar at 5 min</label><input [id]="'nb-a5-' + i" type="number" min="0" max="10" formControlName="apgar5" /></div>
              <div class="grid gap-2"><label [for]="'nb-g-' + i" class="font-medium">Weeks of gestation</label><input [id]="'nb-g-' + i" type="number" min="20" max="45" formControlName="gestationalWeeks" /></div>
              <div class="grid gap-2"><label [for]="'nb-r-' + i" class="font-medium">Birth notification no.</label><input [id]="'nb-r-' + i" maxlength="40" formControlName="birthRegistrationNo" /></div>
              <label class="flex items-center gap-2 self-end pb-2 text-sm"><input type="checkbox" formControlName="nicuHandoff" /> Handed to newborn unit</label>
              @if (b.controls.nicuHandoff.value) {
                <div class="grid gap-2 sm:col-span-2"><label [for]="'nb-n-' + i" class="font-medium">Reason for newborn unit</label><input [id]="'nb-n-' + i" maxlength="300" formControlName="nicuReason" /></div>
              }
              @if (babies.length > 1) { <div class="sm:col-span-2 lg:col-span-4"><button type="button" class="bare text-sm underline" (click)="removeBaby(i)">Remove baby {{ i + 1 }}</button></div> }
            </fieldset>
          }
          @if (babies.length < 4) { <div><button type="button" (click)="addBaby()"><i class="ph ph-plus" aria-hidden="true"></i> Add another baby</button></div> }
        </div>
      }

      @if (error(); as e) { <p role="alert" class="text-sm text-risk-emergent md:col-span-2">{{ e }}</p> }
      <div class="md:col-span-2"><button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">{{ busy() ? 'Saving...' : 'Save delivery' }}</button></div>
    </form>
  `,
})
export class DeliveryForm {
  private readonly api = inject(MaternalApi);
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly announcer = inject(LiveAnnouncer);

  readonly episodeId = input.required<string>();
  readonly saved = output<void>();
  protected readonly modes = MODES;
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  private readonly submitted = signal(false);

  private baby() {
    return this.fb.group({
      sex: ['female'], apgar1: this.fb.control<number | null>(null, [Validators.min(0), Validators.max(10)]), apgar5: this.fb.control<number | null>(null, [Validators.min(0), Validators.max(10)]),
      birthWeightG: this.fb.control<number | null>(null, [Validators.min(200), Validators.max(7000)]), gestationalWeeks: this.fb.control<number | null>(null, [Validators.min(20), Validators.max(45)]),
      nicuHandoff: [false], nicuReason: [''], birthRegistrationNo: [''],
    });
  }
  readonly form = this.fb.group({
    deliveredAt: [nowLocal(), Validators.required], mode: ['SVD'], outcome: ['LIVE_BIRTH'],
    bloodLossMl: this.fb.control<number | null>(null, [Validators.min(0), Validators.max(10000)]), complications: [''],
    newborns: this.fb.array([this.baby()]),
  });
  protected get babies() { return this.form.controls.newborns; }
  protected readonly live = computed(() => this.outcome() === 'LIVE_BIRTH');
  private readonly outcome = signal('LIVE_BIRTH');

  constructor() { this.form.controls.outcome.valueChanges.subscribe((o) => this.outcome.set(o)); }

  protected addBaby(): void { this.babies.push(this.baby()); }
  protected removeBaby(i: number): void { this.babies.removeAt(i); }
  protected atInvalid(): boolean { return this.submitted() && !this.atOk(); }
  private atOk(): boolean {
    const v = this.form.controls.deliveredAt.value;
    return !!v && new Date(v).getTime() <= Date.now() + 300_000;
  }

  save(): void {
    this.submitted.set(true);
    if (!this.atOk() || this.form.invalid) { this.error.set('Check the highlighted values. Apgar scores run 0 to 10 and birth weight 200 to 7000 g.'); return; }
    const v = this.form.getRawValue();
    const live = v.outcome === 'LIVE_BIRTH';
    const newborns: NewbornBody[] = live ? v.newborns.map((b) => ({
      sex: b.sex, apgar1: num(b.apgar1), apgar5: num(b.apgar5), birthWeightG: num(b.birthWeightG), gestationalWeeks: num(b.gestationalWeeks),
      nicuHandoff: b.nicuHandoff, nicuReason: b.nicuHandoff ? b.nicuReason.trim() || null : null, birthRegistrationNo: b.birthRegistrationNo.trim() || null,
    })) : [];
    const body: DeliveryBody = {
      deliveredAt: new Date(v.deliveredAt).toISOString(), mode: v.mode, outcome: v.outcome, bloodLossMl: num(v.bloodLossMl),
      complications: v.complications.trim() || null, newborns,
    };
    this.busy.set(true);
    this.error.set(null);
    this.api.recordDelivery(this.episodeId(), body).subscribe({
      next: () => { this.busy.set(false); void this.announcer.announce('Delivery recorded'); this.saved.emit(); },
      error: (e) => { this.busy.set(false); this.error.set(problemText(e, 'Could not record the delivery.')); },
    });
  }
}
