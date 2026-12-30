import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { FormControl } from '@angular/forms';
import { ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { catchError, combineLatest, debounceTime, distinctUntilChanged, map, of, startWith, switchMap, tap } from 'rxjs';
import { problemText } from '../patients/patients.api';
import { MyPatient, MyPatientsApi, MySchedule, PatientScope } from './my-patients.api';

const TABS: { id: PatientScope; label: string; empty: string }[] = [
  { id: 'today', label: 'Today', empty: 'No patients are booked with you today.' },
  { id: 'upcoming', label: 'Upcoming', empty: 'No upcoming bookings with you.' },
  { id: 'attended', label: 'Previously attended', empty: 'You have not attended any patients yet.' },
];
const TYPE: Record<string, string> = { ANC: 'Antenatal visit', PNC: 'Postnatal visit', OPD: 'Outpatient visit', FOLLOW_UP: 'Follow-up' };
const STATUS: Record<string, { label: string; icon: string; cls: string }> = {
  BOOKED: { label: 'Booked', icon: 'ph-calendar-check', cls: 'text-foreground' },
  CHECKED_IN: { label: 'Arrived', icon: 'ph-sign-in', cls: 'text-risk-elevated' },
  COMPLETED: { label: 'Completed', icon: 'ph-check-circle', cls: 'text-risk-routine' },
  CANCELLED: { label: 'Cancelled', icon: 'ph-x-circle', cls: 'text-muted-foreground' },
  NO_SHOW: { label: 'Did not attend', icon: 'ph-user-minus', cls: 'text-risk-urgent' },
};
const pad = (n: number) => String(n).padStart(2, '0');
const dateInput = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;

/** A clinician's own view: today's duty hours and bookings, then the patients booked with them or attended by them. */
@Component({
  selector: 'ul-my-patients',
  imports: [DatePipe, ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="mb-1 text-2xl font-semibold">My patients</h1>
    <p class="mb-5 text-sm text-muted-foreground">Patients booked with you while you are on duty, and the patients you have attended before.</p>

    <section class="surface mb-6 p-5" aria-labelledby="sched">
      <div class="mb-3 flex flex-wrap items-center gap-x-4 gap-y-1">
        <h2 id="sched" class="text-sm font-medium">Today's schedule</h2>
        @if (schedule(); as s) {
          @if (s.shifts.length) {
            <p class="text-sm text-muted-foreground">On duty
              @for (h of s.shifts; track h.start) { <span class="num ml-1">{{ h.start | date: 'HH:mm' }} to {{ h.end | date: 'HH:mm' }}</span> }
            </p>
          } @else { <p class="text-sm text-muted-foreground">You are not rostered today.</p> }
        }
      </div>
      @if (scheduleError(); as e) { <p role="alert" class="text-risk-emergent">{{ e }}</p> }
      @else if (!schedule()) { <div class="space-y-2" aria-hidden="true"><div class="skeleton h-12 w-full"></div><div class="skeleton h-12 w-full"></div></div> }
      @else {
        <ul class="divide-y divide-border rounded-lg border border-border">
          @for (a of schedule()!.appointments; track a.id) {
            <li role="link" tabindex="0" class="clickable flex flex-wrap items-center gap-3 px-4 py-3 transition-colors hover:bg-muted/60"
                (click)="go(a.patientId)" (keydown.enter)="go(a.patientId)" [attr.aria-label]="'Open record of ' + a.patientName">
              <span class="num w-14 shrink-0 font-medium">{{ a.startAt | date: 'HH:mm' }}</span>
              <span class="min-w-0 grow">
                <span class="block font-medium leading-tight">{{ a.patientName }}</span>
                <span class="block text-sm text-muted-foreground">{{ typeLabel(a.type) }}@if (a.reason) { <span>. {{ a.reason }}</span> }</span>
              </span>
              <span class="inline-flex items-center gap-1.5 text-sm" [class]="st(a.status).cls"><i class="ph-fill" [class]="st(a.status).icon" aria-hidden="true"></i>{{ st(a.status).label }}</span>
              <i class="ph ph-caret-right text-muted-foreground" aria-hidden="true"></i>
            </li>
          } @empty { <li class="px-4 py-6 text-center text-sm text-muted-foreground">Nothing is booked with you today.</li> }
        </ul>
      }
    </section>

    <div class="mb-3 flex flex-wrap items-end justify-between gap-3">
      <div role="tablist" aria-label="Patient lists" class="inline-flex rounded-lg border border-border bg-muted p-1">
        @for (t of tabs; track t.id) {
          <button type="button" role="tab" [id]="'tab-' + t.id" [attr.aria-selected]="scope() === t.id" [attr.aria-controls]="'panel'"
                  class="bare rounded-md px-3 py-1.5 text-sm" [class]="scope() === t.id ? 'bg-card font-medium shadow-sm' : 'text-muted-foreground hover:text-foreground'"
                  (click)="scope.set(t.id)">{{ t.label }}</button>
        }
      </div>
      <div class="grid gap-1">
        <label for="q" class="text-sm font-medium">Find by name</label>
        <input id="q" type="search" [formControl]="q" placeholder="Start typing a name" autocomplete="off" class="w-64" />
      </div>
    </div>

    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }

    <div id="panel" role="tabpanel" [attr.aria-labelledby]="'tab-' + scope()" aria-live="polite">
      @if (loading()) {
        <div class="space-y-2" aria-hidden="true">@for (n of [1, 2, 3, 4]; track n) { <div class="skeleton h-16 w-full"></div> }</div>
      } @else {
        <ul class="surface divide-y divide-border overflow-hidden">
          @for (p of rows(); track p.patientId) {
            <li role="link" tabindex="0" class="clickable group flex flex-wrap items-center gap-4 px-5 py-4 transition-colors hover:bg-muted/60"
                (click)="go(p.patientId)" (keydown.enter)="go(p.patientId)" [attr.aria-label]="'Open record of ' + p.patientName">
              <span class="grid size-10 shrink-0 place-items-center rounded-full bg-accent text-sm font-semibold text-primary ring-1 ring-border" aria-hidden="true">{{ initials(p.patientName) }}</span>
              <span class="min-w-0 grow">
                <span class="block font-medium leading-tight">{{ p.patientName }}</span>
                <span class="block text-sm text-muted-foreground">
                  @if (p.nextAppointment; as n) { Next: <span class="num">{{ n.startAt | date: 'EEE d MMM, HH:mm' }}</span>, {{ typeLabel(n.type) }} }
                  @else { No upcoming booking }
                </span>
              </span>
              <span class="text-right text-sm text-muted-foreground">
                <span class="block">Last visit: @if (p.lastVisitAt) { <span class="num">{{ p.lastVisitAt | date: 'd MMM y' }}</span> } @else { none yet }</span>
                <span class="block"><span class="num">{{ p.visits }}</span> {{ p.visits === 1 ? 'visit' : 'visits' }}</span>
              </span>
              <i class="ph ph-caret-right text-muted-foreground transition-transform group-hover:translate-x-0.5" aria-hidden="true"></i>
            </li>
          } @empty {
            <li class="px-6 py-12 text-center">
              <span class="mx-auto mb-3 grid size-11 place-items-center rounded-full bg-muted text-muted-foreground"><i class="ph ph-users text-xl" aria-hidden="true"></i></span>
              <p class="font-medium">{{ q.value.trim() ? 'No patients match that name' : 'Nobody here yet' }}</p>
              <p class="mx-auto mt-1 max-w-sm text-sm text-muted-foreground">{{ q.value.trim() ? 'Check the spelling or try another list.' : emptyText() }}</p>
            </li>
          }
        </ul>
      }
    </div>
  `,
})
export class MyPatientsPage implements OnInit {
  private readonly api = inject(MyPatientsApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly tabs = TABS;
  readonly scope = signal<PatientScope>('today');
  readonly q = new FormControl('', { nonNullable: true });
  readonly rows = signal<MyPatient[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly schedule = signal<MySchedule | null>(null);
  readonly scheduleError = signal<string | null>(null);

  protected typeLabel = (t: string) => TYPE[t] ?? t;
  protected st = (s: string) => STATUS[s] ?? STATUS['BOOKED'];
  protected emptyText = () => TABS.find((t) => t.id === this.scope())?.empty ?? '';
  protected initials = (n: string) => n.split(/\s+/).slice(0, 2).map((p) => p[0] ?? '').join('').toUpperCase();

  constructor() {
    // The name box waits 300 ms after the last key; changing tabs reloads straight away.
    const name$ = this.q.valueChanges.pipe(debounceTime(300), startWith(this.q.value), map((v) => v.trim()), distinctUntilChanged());
    combineLatest([toObservable(this.scope), name$]).pipe(
      tap(() => { this.loading.set(true); this.error.set(null); }),
      switchMap(([scope, name]) => this.api.patients(scope, name).pipe(
        catchError((e) => { this.error.set(problemText(e, 'Could not load your patients.')); return of<MyPatient[]>([]); }),
      )),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((r) => { this.rows.set(r); this.loading.set(false); });
  }

  ngOnInit(): void {
    this.api.schedule(dateInput(new Date())).subscribe({
      next: (s) => this.schedule.set({ ...s, appointments: [...s.appointments].sort((a, b) => a.startAt.localeCompare(b.startAt)) }),
      error: (e) => this.scheduleError.set(problemText(e, 'Could not load today\'s schedule.')),
    });
  }

  go(patientId: string): void { void this.router.navigate(['/patients', patientId]); }
}
