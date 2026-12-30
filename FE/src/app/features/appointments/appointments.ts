import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { catchError, forkJoin, map, Observable, of } from 'rxjs';
import { debouncedSearch } from '../../core/debounced-search';
import { AuthStore } from '../../core/auth.store';
import { PatientListItem, PatientsApi, problemText } from '../patients/patients.api';
import { Appointment, AppointmentsApi, AppointmentType, Practitioner } from './appointments.api';

const TYPES: { v: AppointmentType; l: string }[] = [
  { v: 'ANC', l: 'Antenatal visit' },
  { v: 'PNC', l: 'Postnatal visit' },
  { v: 'OPD', l: 'Outpatient visit' },
  { v: 'FOLLOW_UP', l: 'Follow-up' },
];
const STATUS: Record<string, { label: string; icon: string; cls: string }> = {
  BOOKED: { label: 'Booked', icon: 'ph-calendar-check', cls: 'text-foreground' },
  CHECKED_IN: { label: 'Arrived', icon: 'ph-sign-in', cls: 'text-risk-elevated' },
  COMPLETED: { label: 'Completed', icon: 'ph-check-circle', cls: 'text-risk-routine' },
  CANCELLED: { label: 'Cancelled', icon: 'ph-x-circle', cls: 'text-muted-foreground' },
  NO_SHOW: { label: 'Did not attend', icon: 'ph-user-minus', cls: 'text-risk-urgent' },
};

const pad = (n: number) => String(n).padStart(2, '0');
const dateInput = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const timeInput = (d: Date) => `${pad(d.getHours())}:${pad(d.getMinutes())}`;
/** A local date and time typed by staff, as an ISO instant. */
const toIso = (date: string, time: string) => new Date(`${date}T${time}`).toISOString();

@Component({
  selector: 'ul-appointments',
  imports: [ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mb-1 flex flex-wrap items-center gap-3">
      <h1 class="grow text-2xl font-semibold">Appointments</h1>
      <button type="button" class="bg-primary text-primary-foreground" (click)="booking.set(!booking())" [attr.aria-expanded]="booking()">
        <i class="ph ph-plus" aria-hidden="true"></i> Book appointment
      </button>
    </div>
    <p class="mb-5 text-sm text-muted-foreground">Booked visits for the dates below. Marking a patient as arrived does not add them to the ward queue; click an arrived row to open the patient and check them in.</p>

    @if (booking()) {
      <section class="surface mb-6 p-5" aria-labelledby="bk">
        <h2 id="bk" class="mb-4 text-sm font-medium">New appointment</h2>
        <form [formGroup]="bookForm" (ngSubmit)="book()" class="grid gap-4 md:grid-cols-2" novalidate>
          <div class="grid gap-2 md:col-span-2">
            <label for="pq" class="font-medium">Patient</label>
            @if (chosen(); as c) {
              <p class="flex items-center gap-3 rounded-lg border border-border bg-accent px-3 py-2 text-sm">
                <span class="grow"><span class="font-medium">{{ c.givenName }} {{ c.familyName }}</span> <span class="num text-muted-foreground">{{ c.mrn }}</span></span>
                <button type="button" class="bare text-sm underline" (click)="chosen.set(null)">Change</button>
              </p>
            } @else {
              <input id="pq" [formControl]="patientQuery" placeholder="Search by name, MRN or national ID" autocomplete="off" aria-describedby="pq-help" />
              <p id="pq-help" class="text-xs text-muted-foreground">Type at least 2 characters. Matches appear as you type; choose a patient.</p>
              @if (searching()) { <p class="text-xs text-muted-foreground" role="status">Searching...</p> }
              @else if (noMatch()) { <p class="text-xs text-muted-foreground" role="status">No patients match "{{ patientQuery.value.trim() }}".</p> }
              @if (results().length) {
                <ul class="divide-y divide-border rounded-lg border border-border bg-card text-sm" role="listbox" aria-label="Matching patients">
                  @for (r of results(); track r.id) {
                    <li><button type="button" class="bare flex w-full items-center justify-between px-3 py-2 text-left hover:bg-accent" (click)="choose(r)">
                      <span>{{ r.givenName }} {{ r.familyName }}</span><span class="num text-muted-foreground">{{ r.mrn }}</span></button></li>
                  }
                </ul>
              }
              @if (patientMissing()) { <p class="text-xs text-risk-emergent">Choose a patient first.</p> }
            }
          </div>
          <div class="grid gap-2">
            <label for="pr" class="font-medium">With</label>
            <select id="pr" formControlName="practitionerId">
              <option value="">Choose a clinician</option>
              @for (p of practitioners(); track p.id) { <option [value]="p.id">{{ p.fullName }} ({{ roleLabel(p.role) }})</option> }
            </select>
          </div>
          <div class="grid gap-2">
            <label for="ty" class="font-medium">Visit type</label>
            <select id="ty" formControlName="type">@for (t of types; track t.v) { <option [value]="t.v">{{ t.l }}</option> }</select>
          </div>
          <div class="grid gap-2"><label for="dt" class="font-medium">Date</label><input id="dt" type="date" formControlName="date" /></div>
          <div class="grid grid-cols-2 gap-3">
            <div class="grid gap-2"><label for="tm" class="font-medium">Start time</label><input id="tm" type="time" formControlName="time" /></div>
            <div class="grid gap-2"><label for="du" class="font-medium">Length (minutes)</label><input id="du" type="number" min="5" max="240" step="5" formControlName="minutes" /></div>
          </div>
          <div class="grid gap-2 md:col-span-2">
            <label for="rs" class="font-medium">Reason <span class="font-normal text-muted-foreground">(optional)</span></label>
            <input id="rs" formControlName="reason" maxlength="500" />
          </div>
          @if (bookError(); as e) { <p role="alert" class="text-sm text-risk-emergent md:col-span-2">{{ e }}</p> }
          <div class="md:col-span-2"><button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">{{ busy() ? 'Booking...' : 'Book appointment' }}</button></div>
        </form>
      </section>
    }

    <div class="mb-3 flex flex-wrap items-end gap-3">
      <div class="grid gap-1"><label for="from" class="text-sm font-medium">From</label><input id="from" type="date" [value]="from()" (change)="from.set($any($event.target).value)" /></div>
      <div class="grid gap-1"><label for="to" class="text-sm font-medium">To</label><input id="to" type="date" [value]="to()" (change)="to.set($any($event.target).value)" /></div>
      <div class="grid gap-1"><label for="who" class="text-sm font-medium">Clinician</label>
        <select id="who" (change)="who.set($any($event.target).value)"><option value="">Everyone</option>@for (p of practitioners(); track p.id) { <option [value]="p.id">{{ p.fullName }}</option> }</select></div>
      <button type="button" (click)="load()">Show</button>
    </div>

    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }

    <div class="overflow-x-auto rounded-lg border border-border bg-card">
      <table class="w-full text-left text-sm">
        <caption class="sr-only">Appointments in the chosen dates</caption>
        <thead class="bg-muted"><tr>
          <th scope="col" class="p-3">When</th><th scope="col" class="p-3">Patient</th><th scope="col" class="p-3">With</th>
          <th scope="col" class="p-3">Type</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3 text-right">Actions</th></tr></thead>
        <tbody>
          @for (a of rows(); track a.id) {
            <tr class="border-t border-border align-top" [class.clickable]="a.status === 'CHECKED_IN'"
                [attr.tabindex]="a.status === 'CHECKED_IN' ? 0 : null" [attr.role]="a.status === 'CHECKED_IN' ? 'link' : null"
                [attr.aria-label]="a.status === 'CHECKED_IN' ? 'Open ' + patientName(a.patientId) : null"
                (click)="openRow(a, $event)" (keydown.enter)="openRow(a, $event)">
              <td class="p-3 whitespace-nowrap"><span class="num">{{ a.startAt | date: 'EEE d MMM, HH:mm' }}</span></td>
              <th scope="row" class="p-3 font-normal">{{ patientName(a.patientId) }}@if (a.reason) { <span class="block text-xs text-muted-foreground">{{ a.reason }}</span> }</th>
              <td class="p-3">{{ practitionerName(a.practitionerId) }}</td>
              <td class="p-3">{{ typeLabel(a.type) }}</td>
              <td class="p-3 whitespace-nowrap" [class]="st(a.status).cls"><i class="ph-fill align-[-2px]" [class]="st(a.status).icon" aria-hidden="true"></i> {{ st(a.status).label }}</td>
              <td class="p-3 text-right whitespace-nowrap">
                @if (a.status === 'BOOKED') {
                  <button type="button" (click)="move(a, 'check-in')" [disabled]="working() === a.id" [attr.aria-label]="'Mark ' + patientName(a.patientId) + ' as arrived'">Arrived</button>
                  <button type="button" class="ml-1" (click)="toggleReschedule(a)" [attr.aria-expanded]="reschedulingId() === a.id" [attr.aria-label]="'Reschedule ' + patientName(a.patientId)">Reschedule</button>
                  <button type="button" class="ml-1" (click)="move(a, 'no-show')" [disabled]="working() === a.id" [attr.aria-label]="'Mark ' + patientName(a.patientId) + ' as did not attend'">No-show</button>
                  <button type="button" class="ml-1" (click)="move(a, 'cancel')" [disabled]="working() === a.id" [attr.aria-label]="'Cancel appointment for ' + patientName(a.patientId)">Cancel</button>
                } @else if (a.status === 'CHECKED_IN') {
                  <button type="button" class="ml-1" (click)="move(a, 'complete')" [disabled]="working() === a.id" [attr.aria-label]="'Complete appointment for ' + patientName(a.patientId)">Complete</button>
                }
              </td>
            </tr>
            @if (reschedulingId() === a.id) {
              <tr class="bg-muted/40"><td colspan="6" class="p-3">
                <form [formGroup]="moveForm" (ngSubmit)="reschedule(a)" class="flex flex-wrap items-end gap-3">
                  <div class="grid gap-1"><label for="rd" class="text-sm font-medium">New date</label><input id="rd" type="date" formControlName="date" /></div>
                  <div class="grid gap-1"><label for="rt" class="text-sm font-medium">Start time</label><input id="rt" type="time" formControlName="time" /></div>
                  <div class="grid gap-1"><label for="rm" class="text-sm font-medium">Length (minutes)</label><input id="rm" type="number" min="5" max="240" step="5" formControlName="minutes" class="w-24" /></div>
                  <button type="submit" class="bg-primary text-primary-foreground" [disabled]="working() === a.id">Save new time</button>
                  <button type="button" class="bare text-sm underline" (click)="reschedulingId.set(null)">Cancel</button>
                </form>
              </td></tr>
            }
          } @empty {
            <tr><td colspan="6" class="p-6 text-center text-muted-foreground">{{ loading() ? 'Loading...' : 'No appointments in these dates.' }}</td></tr>
          }
        </tbody>
      </table>
    </div>
  `,
})
export class AppointmentsPage implements OnInit {
  private readonly api = inject(AppointmentsApi);
  private readonly patientsApi = inject(PatientsApi);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder).nonNullable;
  protected readonly auth = inject(AuthStore);
  protected readonly types = TYPES;

  readonly rows = signal<Appointment[]>([]);
  readonly practitioners = signal<Practitioner[]>([]);
  readonly names = signal<Record<string, string>>({});
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly working = signal<string | null>(null);
  readonly reschedulingId = signal<string | null>(null);

  readonly from = signal(dateInput(new Date()));
  readonly to = signal(dateInput(new Date(Date.now() + 7 * 86_400_000)));
  readonly who = signal('');

  readonly booking = signal(false);
  readonly busy = signal(false);
  readonly bookError = signal<string | null>(null);
  readonly patientQuery = this.fb.control('');
  readonly results = signal<PatientListItem[]>([]);
  readonly searching = signal(false);
  readonly noMatch = signal(false);
  readonly chosen = signal<PatientListItem | null>(null);
  readonly patientMissing = signal(false);
  readonly bookForm = this.fb.group({
    practitionerId: ['', Validators.required], type: ['OPD' as AppointmentType], date: [dateInput(new Date()), Validators.required],
    time: ['09:00', Validators.required], minutes: [30, [Validators.required, Validators.min(5), Validators.max(240)]], reason: [''],
  });
  readonly moveForm = this.fb.group({ date: [''], time: [''], minutes: [30] });
  private readonly practitionerNames = computed(() => Object.fromEntries(this.practitioners().map((p) => [p.id, p.fullName])));

  constructor() {
    debouncedSearch(this.patientQuery.valueChanges, (term) => this.patientsApi.search(term).pipe(map((r) => r.items)))
      .pipe(takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((st) => {
        this.searching.set(st.status === 'loading');
        this.noMatch.set(st.status === 'done' && st.items.length === 0);
        this.results.set(st.status === 'done' ? st.items : []);
      });
  }

  /** An arrived (checked-in) row opens the patient. Clicks on the row's own buttons are left to those buttons. */
  protected openRow(a: Appointment, e: Event): void {
    if (a.status !== 'CHECKED_IN') return;
    if ((e.target as HTMLElement).closest('button, a, input, select, textarea')) return;
    void this.router.navigate(['/patients', a.patientId]);
  }

  ngOnInit(): void {
    this.api.practitioners().subscribe({
      next: (p) => {
        this.practitioners.set(p);
        // A clinician most often books for themselves.
        const me = this.auth.user()?.id;
        if (me && p.some((x) => x.id === me)) this.bookForm.controls.practitionerId.setValue(me);
      },
      error: () => this.practitioners.set([]),
    });
    this.load();
  }

  protected st = (s: string) => STATUS[s] ?? STATUS['BOOKED'];
  protected typeLabel = (t: string) => TYPES.find((x) => x.v === t)?.l ?? t;
  protected roleLabel = (r: string) => ({ OB_GYN: 'Doctor', MIDWIFE: 'Midwife', NURSE: 'Nurse' } as Record<string, string>)[r] ?? r;
  protected patientName = (id: string) => this.names()[id] ?? 'Patient';
  protected practitionerName = (id: string) => this.practitionerNames()[id] ?? 'Clinician';

  load(): void {
    this.loading.set(true);
    const from = new Date(`${this.from()}T00:00`);
    const to = new Date(`${this.to()}T23:59:59`);
    if (!(from.getTime() <= to.getTime())) { this.loading.set(false); this.error.set('The end date must not be before the start date.'); return; }
    this.api.list(from, to, this.who() || undefined).subscribe({
      next: (r) => {
        this.rows.set([...r].sort((a, b) => a.startAt.localeCompare(b.startAt)));
        this.error.set(null);
        this.loading.set(false);
        this.resolveNames(r);
      },
      error: (e) => { this.loading.set(false); this.error.set(problemText(e, 'Could not load appointments.')); },
    });
  }

  /** The list only carries patient ids; look each one up once so staff see names. */
  private resolveNames(list: Appointment[]): void {
    const known = this.names();
    const missing = [...new Set(list.map((a) => a.patientId))].filter((id) => !(id in known));
    if (!missing.length) return;
    const calls: Record<string, Observable<{ givenName: string; familyName: string } | null>> = {};
    for (const id of missing) calls[id] = this.patientsApi.get(id).pipe(catchError(() => of(null)));
    forkJoin(calls).subscribe((res) => {
      const next = { ...this.names() };
      for (const [id, p] of Object.entries(res)) if (p) next[id] = `${p.givenName} ${p.familyName}`;
      this.names.set(next);
    });
  }

  choose(p: PatientListItem): void { this.chosen.set(p); this.results.set([]); this.patientQuery.reset(''); this.patientMissing.set(false); }

  book(): void {
    const p = this.chosen();
    this.patientMissing.set(!p);
    if (!p || this.bookForm.invalid) { this.bookForm.markAllAsTouched(); if (this.bookForm.invalid) this.bookError.set('Choose a clinician, date, time and a length of 5 to 240 minutes.'); return; }
    const v = this.bookForm.getRawValue();
    const start = toIso(v.date, v.time);
    const end = new Date(new Date(start).getTime() + v.minutes * 60_000).toISOString();
    this.busy.set(true);
    this.bookError.set(null);
    this.api.book({ patientId: p.id, practitionerId: v.practitionerId, type: v.type, startAt: start, endAt: end, reason: v.reason.trim() || null }).subscribe({
      next: () => {
        this.busy.set(false);
        this.booking.set(false);
        this.chosen.set(null);
        this.bookForm.controls.reason.reset('');
        void this.announcer.announce('Appointment booked');
        this.from.set(v.date < this.from() ? v.date : this.from());
        this.to.set(v.date > this.to() ? v.date : this.to());
        this.load();
      },
      error: (e) => { this.busy.set(false); this.bookError.set(problemText(e, 'Could not book the appointment.')); },
    });
  }

  move(a: Appointment, action: 'check-in' | 'complete' | 'cancel' | 'no-show'): void {
    this.working.set(a.id);
    this.api.transition(a.id, action).subscribe({
      next: () => { this.working.set(null); this.error.set(null); void this.announcer.announce('Appointment updated'); this.load(); },
      error: (e) => { this.working.set(null); this.error.set(problemText(e, 'Could not update the appointment.')); this.load(); },
    });
  }

  protected toggleReschedule(a: Appointment): void {
    if (this.reschedulingId() === a.id) { this.reschedulingId.set(null); return; }
    this.reschedulingId.set(a.id);
    const s = new Date(a.startAt);
    this.moveForm.setValue({ date: dateInput(s), time: timeInput(s), minutes: Math.max(5, Math.round((new Date(a.endAt).getTime() - s.getTime()) / 60_000)) });
  }

  reschedule(a: Appointment): void {
    const v = this.moveForm.getRawValue();
    if (!v.date || !v.time || v.minutes < 5) { this.error.set('Enter a new date, time and length.'); return; }
    const start = toIso(v.date, v.time);
    const end = new Date(new Date(start).getTime() + v.minutes * 60_000).toISOString();
    this.working.set(a.id);
    this.api.reschedule(a.id, start, end).subscribe({
      next: () => { this.working.set(null); this.reschedulingId.set(null); this.error.set(null); void this.announcer.announce('Appointment moved'); this.load(); },
      error: (e) => { this.working.set(null); this.error.set(problemText(e, 'Could not move the appointment.')); },
    });
  }
}
