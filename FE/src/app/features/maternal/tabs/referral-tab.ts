import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { problemText } from '../../patients/patients.api';
import { MaternalApi, Referral, ReferralStatus, ReferralType } from '../maternal.api';

const TYPES: { v: ReferralType; l: string }[] = [
  { v: 'MENTAL_HEALTH', l: 'Mental health support' },
  { v: 'OBSTETRIC_EMERGENCY', l: 'Obstetric emergency' },
  { v: 'NICU', l: 'Newborn intensive care' },
  { v: 'LACTATION', l: 'Lactation support' },
];
const STATUS: Record<string, { label: string; icon: string; cls: string }> = {
  REQUESTED: { label: 'Requested', icon: 'ph-paper-plane-tilt', cls: 'text-risk-elevated' },
  SCHEDULED: { label: 'Scheduled', icon: 'ph-calendar-check', cls: 'text-foreground' },
  ATTENDED: { label: 'Attended', icon: 'ph-check-circle', cls: 'text-risk-routine' },
  DECLINED: { label: 'Declined', icon: 'ph-hand-palm', cls: 'text-risk-urgent' },
  CANCELLED: { label: 'Cancelled', icon: 'ph-x-circle', cls: 'text-muted-foreground' },
};

/** Referrals for this patient. The server decides which status can follow which; the buttons offered mirror its rules. */
@Component({
  selector: 'ul-referral-tab',
  imports: [ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error(); as e) { <p role="alert" class="mb-3 text-sm text-risk-emergent">{{ e }}</p> }

    <section class="surface mb-5 p-5" aria-labelledby="ref-h">
      <h2 id="ref-h" class="mb-3 text-sm font-medium">Referrals</h2>
      <ul class="divide-y divide-border text-sm">
        @for (r of rows(); track r.id) {
          <li class="py-3">
            <div class="flex flex-wrap items-center gap-x-4 gap-y-1">
              <span class="grow"><span class="font-medium">{{ typeLabel(r.type) }}</span>@if (r.destination) { <span class="text-muted-foreground"> to {{ r.destination }}</span> }
                <span class="block text-xs text-muted-foreground">Requested {{ r.requestedAt | date: 'medium' }}@if (r.scheduledFor) { · appointment {{ r.scheduledFor | date: 'medium' }} }@if (r.attendedAt) { · attended {{ r.attendedAt | date: 'mediumDate' }} }</span></span>
              <span class="inline-flex items-center gap-1.5 whitespace-nowrap" [class]="st(r.status).cls"><i class="ph-fill" [class]="st(r.status).icon" aria-hidden="true"></i>{{ st(r.status).label }}</span>
            </div>
            @if (r.status === 'REQUESTED' || r.status === 'SCHEDULED') {
              <div class="mt-2 flex flex-wrap items-end gap-2">
                @if (r.status === 'REQUESTED') {
                  @if (scheduling() === r.id) {
                    <div class="grid gap-1"><label [for]="'when-' + r.id" class="text-xs font-medium">Appointment date and time</label>
                      <input [id]="'when-' + r.id" type="datetime-local" [formControl]="when" /></div>
                    <button type="button" class="bg-primary text-primary-foreground" (click)="schedule(r)" [disabled]="busyId() === r.id">Save appointment</button>
                    <button type="button" class="bare text-sm underline" (click)="scheduling.set(null)">Cancel</button>
                  } @else { <button type="button" (click)="scheduling.set(r.id)" [attr.aria-label]="'Schedule ' + typeLabel(r.type) + ' referral'">Schedule</button> }
                } @else {
                  <button type="button" (click)="move(r, 'ATTENDED')" [disabled]="busyId() === r.id">Mark attended</button>
                }
                @if (scheduling() !== r.id) {
                  <button type="button" (click)="move(r, 'DECLINED')" [disabled]="busyId() === r.id">Patient declined</button>
                  <button type="button" (click)="move(r, 'CANCELLED')" [disabled]="busyId() === r.id">Cancel referral</button>
                }
              </div>
            }
          </li>
        } @empty { <li class="py-3 text-muted-foreground">{{ loaded() ? 'No referrals yet.' : 'Loading...' }}</li> }
      </ul>
    </section>

    <form [formGroup]="form" (ngSubmit)="create()" class="surface grid gap-4 p-5 md:grid-cols-2" novalidate aria-labelledby="new-ref">
      <h2 id="new-ref" class="text-sm font-medium md:col-span-2">New referral</h2>
      <div class="grid gap-2"><label for="rf-t" class="font-medium">Type</label>
        <select id="rf-t" formControlName="type">@for (t of types; track t.v) { <option [value]="t.v">{{ t.l }}</option> }</select></div>
      <div class="grid gap-2"><label for="rf-d" class="font-medium">Refer to <span class="font-normal text-muted-foreground">(optional)</span></label>
        <input id="rf-d" formControlName="destination" maxlength="200" placeholder="Unit or facility" /></div>
      <div class="grid gap-2 md:col-span-2"><label for="rf-n" class="font-medium">Notes <span class="font-normal text-muted-foreground">(optional)</span></label>
        <textarea id="rf-n" rows="2" maxlength="1000" formControlName="notes"></textarea></div>
      <div class="md:col-span-2"><button type="submit" class="bg-primary text-primary-foreground" [disabled]="creating()">{{ creating() ? 'Sending...' : 'Create referral' }}</button></div>
    </form>
  `,
})
export class ReferralTab implements OnInit {
  private readonly api = inject(MaternalApi);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly fb = inject(FormBuilder).nonNullable;
  readonly patientId = input.required<string>();
  readonly episodeId = input.required<string>();

  protected readonly types = TYPES;
  readonly rows = signal<Referral[]>([]);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);
  readonly creating = signal(false);
  readonly busyId = signal<string | null>(null);
  readonly scheduling = signal<string | null>(null);
  readonly form = this.fb.group({ type: ['MENTAL_HEALTH' as ReferralType], destination: [''], notes: [''] });
  readonly when = this.fb.control('');

  protected st = (s: string) => STATUS[s] ?? STATUS['REQUESTED'];
  protected typeLabel = (t: string) => TYPES.find((x) => x.v === t)?.l ?? t;

  ngOnInit(): void { this.load(); }

  load(): void {
    this.api.referrals(this.patientId()).subscribe({
      next: (r) => { this.rows.set([...r].sort((a, b) => b.requestedAt.localeCompare(a.requestedAt))); this.loaded.set(true); },
      error: (e) => { this.loaded.set(true); this.error.set(problemText(e, 'Could not load referrals.')); },
    });
  }

  create(): void {
    const v = this.form.getRawValue();
    this.creating.set(true);
    this.error.set(null);
    this.api.refer({ patientId: this.patientId(), episodeId: this.episodeId(), escalationId: null, type: v.type, destination: v.destination.trim() || null, notes: v.notes.trim() || null }).subscribe({
      next: () => { this.creating.set(false); this.form.patchValue({ destination: '', notes: '' }); void this.announcer.announce('Referral created'); this.load(); },
      error: (e) => { this.creating.set(false); this.error.set(problemText(e, 'Could not create the referral.')); },
    });
  }

  schedule(r: Referral): void {
    const w = this.when.value;
    if (!w) { this.error.set('Choose the appointment date and time.'); return; }
    this.update(r, 'SCHEDULED', new Date(w).toISOString());
  }
  move(r: Referral, status: ReferralStatus): void { this.update(r, status, null); }

  private update(r: Referral, status: ReferralStatus, scheduledFor: string | null): void {
    this.busyId.set(r.id);
    this.api.referralStatus(r.id, status, scheduledFor).subscribe({
      next: () => { this.busyId.set(null); this.scheduling.set(null); this.when.reset(''); this.error.set(null); void this.announcer.announce('Referral updated'); this.load(); },
      error: (e) => { this.busyId.set(null); this.error.set(problemText(e, 'Could not update the referral.')); this.load(); },
    });
  }
}
