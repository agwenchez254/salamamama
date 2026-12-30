import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { PatientsApi, RegisterBody, Sex, problemText } from './patients.api';

@Component({
  selector: 'ul-register-patient',
  imports: [ReactiveFormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/patients" class="text-sm text-muted-foreground hover:text-foreground"><i class="ph ph-arrow-left align-[-2px]" aria-hidden="true"></i> Back to search</a>
    <h1 class="mt-3 text-2xl font-semibold">Register a patient</h1>
    <p class="mt-1 mb-6 text-sm text-muted-foreground">An MRN is assigned automatically. Consent and check-in come next.</p>

    <form [formGroup]="form" (ngSubmit)="submit()" novalidate class="surface max-w-2xl space-y-5 p-6">
      @if (error(); as e) {
        <p role="alert" class="flex items-start gap-2 rounded-lg border border-risk-emergent/30 bg-risk-emergent/5 px-3 py-2.5 text-sm text-risk-emergent"><i class="ph ph-warning-circle mt-0.5" aria-hidden="true"></i>{{ e }}</p>
      }

      <div class="grid gap-5 sm:grid-cols-2">
        <div class="grid gap-2">
          <label for="given" class="font-medium">Given name</label>
          <input id="given" formControlName="givenName" autocomplete="off" [attr.aria-invalid]="bad('givenName')" aria-describedby="given-err" />
          @if (bad('givenName')) { <p id="given-err" class="text-xs text-risk-emergent">Enter the given name.</p> }
        </div>
        <div class="grid gap-2">
          <label for="family" class="font-medium">Family name</label>
          <input id="family" formControlName="familyName" autocomplete="off" [attr.aria-invalid]="bad('familyName')" aria-describedby="family-err" />
          @if (bad('familyName')) { <p id="family-err" class="text-xs text-risk-emergent">Enter the family name.</p> }
        </div>
        <div class="grid gap-2">
          <label for="dob" class="font-medium">Date of birth</label>
          <input id="dob" type="date" formControlName="birthDate" [max]="today" [attr.aria-invalid]="bad('birthDate')" aria-describedby="dob-err" />
          @if (bad('birthDate')) { <p id="dob-err" class="text-xs text-risk-emergent">Enter a date of birth in the past.</p> }
        </div>
        <div class="grid gap-2">
          <label for="sex" class="font-medium">Sex</label>
          <select id="sex" formControlName="sex">
            @for (s of sexes; track s.v) { <option [value]="s.v">{{ s.l }}</option> }
          </select>
        </div>
        <div class="grid gap-2">
          <label for="nid" class="font-medium">National ID <span class="font-normal text-muted-foreground">(optional)</span></label>
          <input id="nid" formControlName="nationalId" autocomplete="off" inputmode="numeric" aria-describedby="nid-help" />
          <p id="nid-help" class="text-xs text-muted-foreground">Used to catch duplicates. Stored encrypted.</p>
        </div>
        <div class="grid gap-2">
          <label for="phone" class="font-medium">Phone <span class="font-normal text-muted-foreground">(optional)</span></label>
          <input id="phone" type="tel" formControlName="phone" autocomplete="off" placeholder="+254 ..." />
        </div>
      </div>
      <div class="grid gap-2">
        <label for="addr" class="font-medium">Address <span class="font-normal text-muted-foreground">(optional)</span></label>
        <input id="addr" formControlName="address" autocomplete="off" />
      </div>

      <div class="flex items-center gap-3 border-t border-border pt-5">
        <button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">{{ busy() ? 'Registering...' : 'Register patient' }}</button>
        <a routerLink="/patients" class="btn">Cancel</a>
      </div>
    </form>
  `,
})
export class RegisterPatientPage {
  private readonly api = inject(PatientsApi);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly sexes: { v: Sex; l: string }[] = [
    { v: 'female', l: 'Female' }, { v: 'male', l: 'Male' }, { v: 'other', l: 'Other' }, { v: 'unknown', l: 'Not stated' },
  ];

  readonly form = this.fb.group({
    givenName: ['', [Validators.required, Validators.maxLength(100)]],
    familyName: ['', [Validators.required, Validators.maxLength(100)]],
    birthDate: ['', Validators.required],
    sex: ['female' as Sex, Validators.required],
    nationalId: ['', Validators.maxLength(30)],
    phone: ['', Validators.maxLength(30)],
    address: ['', Validators.maxLength(300)],
  });
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  bad(name: 'givenName' | 'familyName' | 'birthDate'): boolean {
    const c = this.form.controls[name];
    return (c.invalid && c.touched) || (name === 'birthDate' && c.touched && c.value > this.today);
  }

  submit(): void {
    this.form.markAllAsTouched();
    const v = this.form.getRawValue();
    if (this.form.invalid || v.birthDate > this.today) { this.error.set('Fix the highlighted fields.'); return; }
    this.error.set(null);
    this.busy.set(true);
    const body: RegisterBody = {
      givenName: v.givenName.trim(), familyName: v.familyName.trim(), birthDate: v.birthDate, sex: v.sex,
      nationalId: v.nationalId.trim() || null, phone: v.phone.trim() || null, address: v.address.trim() || null,
    };
    this.api.register(body).subscribe({
      next: (p) => void this.router.navigate(['/patients', p.id], { queryParams: { new: 1 } }),
      error: (e) => { this.busy.set(false); this.error.set(problemText(e, 'Could not register the patient.')); },
    });
  }
}
