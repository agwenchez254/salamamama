import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthStore } from '../../core/auth.store';
import { EntitlementsStore } from '../../core/entitlements.store';
import { Consent, EncounterClass, Patient, PatientsApi, Ward, problemText } from './patients.api';

const PURPOSES = [
  { v: 'TREATMENT', l: 'Treatment and care' },
  { v: 'BILLING', l: 'Billing and insurance' },
  { v: 'HIE_SHARING', l: 'Sharing with another provider' },
  { v: 'RESEARCH', l: 'Research' },
];
const BASES = [
  { v: 'CONSENT', l: 'Patient consent' },
  { v: 'VITAL_INTERESTS', l: 'Vital interests (emergency)' },
  { v: 'LEGAL_OBLIGATION', l: 'Legal obligation' },
  { v: 'CONTRACT', l: 'Contract' },
];
const CLASSES: { v: EncounterClass; l: string; hint: string }[] = [
  { v: 'OPD', l: 'Outpatient', hint: 'Visit and go home' },
  { v: 'EMERGENCY', l: 'Emergency', hint: 'Seen first; priority is capped at Very urgent' },
  { v: 'IPD', l: 'Inpatient', hint: 'Admission to a ward' },
];

@Component({
  selector: 'ul-patient-detail',
  imports: [ReactiveFormsModule, RouterLink, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/patients" class="text-sm text-muted-foreground hover:text-foreground"><i class="ph ph-arrow-left align-[-2px]" aria-hidden="true"></i> All patients</a>

    @if (loadError(); as e) {
      <p role="alert" class="mt-4 text-risk-emergent">{{ e }}</p>
    } @else if (patient(); as p) {
      @if (isNew()) {
        <p role="status" class="mt-4 flex items-center gap-2 rounded-lg border border-risk-routine/30 bg-risk-routine/5 px-3 py-2.5 text-sm text-risk-routine"><i class="ph-fill ph-check-circle" aria-hidden="true"></i>Registered. Next: record consent, then check the patient in.</p>
      }

      <header class="mt-4 mb-6 flex flex-wrap items-center gap-4">
        <span class="grid size-14 place-items-center rounded-full bg-accent text-lg font-semibold text-primary ring-1 ring-border" aria-hidden="true">{{ p.givenName[0] }}{{ p.familyName[0] }}</span>
        <div class="grow">
          <h1 class="text-2xl font-semibold">{{ p.givenName }} {{ p.familyName }}</h1>
          <p class="text-sm text-muted-foreground"><span class="num">{{ p.mrn }}</span> · born {{ p.birthDate }} · {{ p.sex }}</p>
        </div>
        @if (maternalOn()) { <a [routerLink]="['/maternal/patients', p.id]" class="btn"><i class="ph ph-baby" aria-hidden="true"></i> Maternal record</a> }
      </header>

      <div class="grid items-start gap-6 lg:grid-cols-[1fr_1.1fr] lg:gap-8">
        <!-- left: details and consent -->
        <div class="space-y-6">
          <section class="surface p-5" aria-labelledby="det">
            <h2 id="det" class="mb-3 text-sm font-medium">Details</h2>
            <dl class="grid grid-cols-[7rem_1fr] gap-y-2 text-sm">
              <dt class="text-muted-foreground">Phone</dt><dd>{{ p.phone || 'Not recorded' }}</dd>
              <dt class="text-muted-foreground">National ID</dt><dd class="num">{{ p.nationalId || 'Not recorded' }}</dd>
              <dt class="text-muted-foreground">Address</dt><dd>{{ p.address || 'Not recorded' }}</dd>
            </dl>
          </section>

          <section class="surface p-5" aria-labelledby="con">
            <h2 id="con" class="mb-3 text-sm font-medium">Consent</h2>
            <ul class="mb-4 divide-y divide-border text-sm">
              @for (c of consents(); track c.id) {
                <li class="flex items-center justify-between gap-3 py-2.5">
                  <span>{{ label(purposes, c.purpose) }}<span class="block text-xs text-muted-foreground">{{ label(bases, c.lawfulBasis) }}@if (c.recipient) { · to {{ c.recipient }} } · {{ c.grantedAt | date: 'mediumDate' }}</span></span>
                  <span class="inline-flex items-center gap-1.5 text-xs" [class]="c.granted ? 'text-risk-routine' : 'text-risk-urgent'">
                    <i class="ph-fill" [class]="c.granted ? 'ph-check-circle' : 'ph-x-circle'" aria-hidden="true"></i>{{ c.granted ? 'Granted' : 'Withdrawn' }}
                  </span>
                </li>
              } @empty { <li class="py-3 text-muted-foreground">No consent recorded yet.</li> }
            </ul>

            <form [formGroup]="consentForm" (ngSubmit)="saveConsent()" class="grid gap-3 border-t border-border pt-4" novalidate>
              <div class="grid gap-2">
                <label for="purpose" class="font-medium">Purpose</label>
                <select id="purpose" formControlName="purpose">@for (o of purposes; track o.v) { <option [value]="o.v">{{ o.l }}</option> }</select>
              </div>
              <div class="grid gap-2">
                <label for="basis" class="font-medium">Lawful basis</label>
                <select id="basis" formControlName="lawfulBasis">@for (o of bases; track o.v) { <option [value]="o.v">{{ o.l }}</option> }</select>
              </div>
              @if (needsRecipient()) {
                <div class="grid gap-2">
                  <label for="rcp" class="font-medium">Who will receive the data?</label>
                  <input id="rcp" formControlName="recipient" aria-describedby="rcp-err" [attr.aria-invalid]="recipientMissing()" />
                  @if (recipientMissing()) { <p id="rcp-err" class="text-xs text-risk-emergent">Name the recipient for third-party sharing.</p> }
                </div>
              }
              <fieldset class="flex gap-5 text-sm">
                <legend class="sr-only">Decision</legend>
                <label class="flex items-center gap-2"><input type="radio" formControlName="granted" [value]="true" /> Granted</label>
                <label class="flex items-center gap-2"><input type="radio" formControlName="granted" [value]="false" /> Withdrawn</label>
              </fieldset>
              @if (consentError(); as e) { <p role="alert" class="text-sm text-risk-emergent">{{ e }}</p> }
              <div><button type="submit" [disabled]="consentBusy()">{{ consentBusy() ? 'Saving...' : 'Record consent' }}</button></div>
            </form>
          </section>
        </div>

        <!-- right: check in -->
        <section class="surface p-5" aria-labelledby="chk">
          <h2 id="chk" class="text-sm font-medium">Check in</h2>
          <p class="mb-4 mt-1 text-sm text-muted-foreground">Adds the patient to the ward queue. A nurse sets the final priority at triage.</p>

          @if (queued(); as q) {
            <div role="status" class="rounded-lg border border-risk-routine/30 bg-risk-routine/5 p-4 text-sm">
              <p class="flex items-center gap-2 font-medium text-risk-routine"><i class="ph-fill ph-check-circle" aria-hidden="true"></i>Checked in and waiting</p>
              <p class="mt-1 text-muted-foreground">{{ q }}</p>
              <div class="mt-3 flex gap-2"><a routerLink="/queue" class="btn">Open ward queue</a><button type="button" class="bare btn" (click)="queued.set(null)">Check in again</button></div>
            </div>
          } @else {
            <form [formGroup]="visitForm" (ngSubmit)="checkIn()" class="grid gap-4" novalidate>
              <fieldset class="grid gap-2">
                <legend class="mb-1 font-medium text-[.8125rem]">Visit type</legend>
                <div class="grid gap-2 sm:grid-cols-3">
                  @for (c of classes; track c.v) {
                    <label class="cursor-pointer rounded-lg border border-input p-3 text-sm transition-colors has-[:checked]:border-primary has-[:checked]:bg-accent">
                      <input type="radio" formControlName="encounterClass" [value]="c.v" class="sr-only" />
                      <span class="block font-medium">{{ c.l }}</span><span class="block text-xs text-muted-foreground">{{ c.hint }}</span>
                    </label>
                  }
                </div>
              </fieldset>
              <div class="grid gap-2">
                <label for="ward" class="font-medium">Ward <span class="font-normal text-muted-foreground">(optional)</span></label>
                <select id="ward" formControlName="wardId"><option value="">Not assigned yet</option>@for (w of wards(); track w.id) { <option [value]="w.id">{{ w.name }}</option> }</select>
              </div>
              <div class="grid gap-2">
                <label for="cc" class="font-medium">Reason for visit</label>
                <input id="cc" formControlName="chiefComplaint" maxlength="500" placeholder="For example: headache and blurred vision" />
              </div>
              @if (visitError(); as e) { <p role="alert" class="text-sm text-risk-emergent">{{ e }}</p> }
              <div><button type="submit" class="bg-primary text-primary-foreground" [disabled]="visitBusy()">{{ visitBusy() ? 'Checking in...' : 'Check in patient' }}</button></div>
            </form>
          }
        </section>
      </div>
    } @else {
      <div class="mt-6 space-y-3" aria-hidden="true"><div class="skeleton h-14 w-72"></div><div class="skeleton h-40 w-full"></div></div>
    }
  `,
})
export class PatientDetailPage {
  private readonly api = inject(PatientsApi);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly ent = inject(EntitlementsStore);
  protected readonly auth = inject(AuthStore);

  readonly patientId = input.required<string>();
  /** Set to "1" by the registration screen. */
  readonly isNew = input<string | undefined>(undefined, { alias: 'new' });

  protected readonly purposes = PURPOSES;
  protected readonly bases = BASES;
  protected readonly classes = CLASSES;
  protected readonly maternalOn = computed(() => this.ent.has('MATERNAL_SALAMAMAMA') && this.auth.hasAnyRole('OB_GYN', 'MIDWIFE', 'NURSE'));

  readonly patient = signal<Patient | null>(null);
  readonly consents = signal<Consent[]>([]);
  readonly wards = signal<Ward[]>([]);
  readonly loadError = signal<string | null>(null);

  readonly consentForm = this.fb.group({ purpose: ['TREATMENT'], lawfulBasis: ['CONSENT'], recipient: [''], granted: [true] });
  readonly consentBusy = signal(false);
  readonly consentError = signal<string | null>(null);
  private readonly recipientTouched = signal(false);

  readonly visitForm = this.fb.group({ encounterClass: ['OPD' as EncounterClass], wardId: [''], chiefComplaint: ['', Validators.maxLength(500)] });
  readonly visitBusy = signal(false);
  readonly visitError = signal<string | null>(null);
  readonly queued = signal<string | null>(null);

  constructor() {
    effect(() => {
      const id = this.patientId();
      this.api.get(id).subscribe({
        next: (p) => this.patient.set(p),
        error: (e) => this.loadError.set(problemText(e, 'Could not load this patient.')),
      });
      this.loadConsents(id);
      this.api.wards().subscribe({ next: (w) => this.wards.set(w), error: () => this.wards.set([]) });
    });
    this.consentForm.controls.purpose.valueChanges.subscribe(() => this.consentError.set(null));
  }

  protected label(list: { v: string; l: string }[], v: string): string { return list.find((x) => x.v === v)?.l ?? v; }

  needsRecipient(): boolean {
    const v = this.consentForm.getRawValue();
    return v.granted && v.lawfulBasis === 'CONSENT' && (v.purpose === 'HIE_SHARING' || v.purpose === 'RESEARCH');
  }
  recipientMissing(): boolean { return this.recipientTouched() && !this.consentForm.getRawValue().recipient.trim(); }

  private loadConsents(id: string): void { this.api.consents(id).subscribe({ next: (c) => this.consents.set(c), error: () => this.consents.set([]) }); }

  saveConsent(): void {
    const v = this.consentForm.getRawValue();
    if (this.needsRecipient() && !v.recipient.trim()) { this.recipientTouched.set(true); return; }
    this.consentBusy.set(true);
    this.consentError.set(null);
    this.api.recordConsent(this.patientId(), { purpose: v.purpose, lawfulBasis: v.lawfulBasis, recipient: this.needsRecipient() ? v.recipient.trim() : null, granted: v.granted }).subscribe({
      next: () => {
        this.consentBusy.set(false);
        this.loadConsents(this.patientId());
        void this.announcer.announce('Consent recorded');
      },
      error: (e) => { this.consentBusy.set(false); this.consentError.set(problemText(e, 'Could not record consent.')); },
    });
  }

  checkIn(): void {
    const v = this.visitForm.getRawValue();
    this.visitBusy.set(true);
    this.visitError.set(null);
    this.api.openEncounter({
      patientId: this.patientId(), encounterClass: v.encounterClass, wardId: v.wardId || null,
      priority: null, chiefComplaint: v.chiefComplaint.trim() || null,
    }).subscribe({
      next: (e) => {
        this.visitBusy.set(false);
        this.queued.set(`Status ${e.status.toLowerCase()}, provisional priority ${e.priority}. A nurse or clinician will triage next.`);
        this.visitForm.controls.chiefComplaint.reset('');
        void this.announcer.announce('Patient checked in');
      },
      error: (e) => { this.visitBusy.set(false); this.visitError.set(problemText(e, 'Could not check the patient in.')); },
    });
  }
}
