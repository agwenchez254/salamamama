import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { problemText } from '../patients/patients.api';
import { OnDuty, RosterApi, Slot } from '../roster/roster.api';
import { BookingApi, MyAppointment, VisitType } from './booking.api';

const TYPES: { v: VisitType; l: string; hint: string }[] = [
  { v: 'ANC', l: 'Pregnancy check-up', hint: 'Antenatal visit' },
  { v: 'PNC', l: 'Check-up after birth', hint: 'Postnatal visit' },
  { v: 'OPD', l: 'General visit', hint: 'Outpatient visit' },
  { v: 'FOLLOW_UP', l: 'Follow-up', hint: 'Return visit' },
];
const ROLE: Record<string, string> = { OB_GYN: 'Doctor', MIDWIFE: 'Midwife', NURSE: 'Nurse' };
const STATUS: Record<string, { label: string; icon: string; cls: string }> = {
  BOOKED: { label: 'Booked', icon: 'ph-calendar-check', cls: 'text-foreground' },
  CHECKED_IN: { label: 'You have arrived', icon: 'ph-sign-in', cls: 'text-risk-elevated' },
  COMPLETED: { label: 'Completed', icon: 'ph-check-circle', cls: 'text-risk-routine' },
  CANCELLED: { label: 'Cancelled', icon: 'ph-x-circle', cls: 'text-muted-foreground' },
  NO_SHOW: { label: 'Missed', icon: 'ph-user-minus', cls: 'text-risk-urgent' },
};
const pad = (n: number) => String(n).padStart(2, '0');
const dateInput = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;

/** A mother books her own visit: pick a day, pick someone on duty, pick a free time. */
@Component({
  selector: 'ul-book-appointment',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="mb-1 text-2xl font-semibold">Book an appointment</h1>
    <p class="mb-6 text-sm text-muted-foreground">Choose a day, then a doctor or midwife who is working that day, then a time that is free.</p>

    <section class="surface mb-8 p-5" aria-labelledby="bk">
      <h2 id="bk" class="sr-only">New appointment</h2>

      <div class="grid gap-2 sm:max-w-xs">
        <label for="day" class="font-medium">1. Day</label>
        <input id="day" type="date" [value]="date()" [min]="today" (change)="pickDate($any($event.target).value)" />
      </div>

      <div class="mt-6">
        <h3 class="mb-2 font-medium">2. Who would you like to see?</h3>
        @if (loadingDuty()) {
          <div class="space-y-2" aria-hidden="true"><div class="skeleton h-14 w-full"></div><div class="skeleton h-14 w-full"></div></div>
        } @else if (!onDuty().length) {
          <p class="rounded-lg border border-dashed border-border p-4 text-sm text-muted-foreground">No one is on duty that day, try another date.</p>
        } @else {
          <ul class="grid gap-2 sm:grid-cols-2" role="listbox" aria-label="Doctors and midwives on duty">
            @for (d of onDuty(); track d.userId) {
              <li>
                <div role="option" tabindex="0" [attr.aria-selected]="chosen()?.userId === d.userId"
                     class="clickable flex items-center gap-3 rounded-lg border p-3 transition-colors hover:bg-accent"
                     [class]="chosen()?.userId === d.userId ? 'border-primary bg-accent' : 'border-border bg-card'"
                     (click)="choose(d)" (keydown.enter)="choose(d)" (keydown.space)="$event.preventDefault(); choose(d)">
                  <span class="grid size-10 shrink-0 place-items-center rounded-full bg-muted text-muted-foreground"><i class="ph ph-stethoscope text-lg" aria-hidden="true"></i></span>
                  <span class="min-w-0 grow">
                    <span class="block font-medium leading-tight">{{ d.fullName }}</span>
                    <span class="block text-sm text-muted-foreground">{{ roleLabel(d.role) }}, on duty
                      @for (w of d.windows; track w.start; let last = $last) { <span class="num">{{ w.start | date: 'HH:mm' }} to {{ w.end | date: 'HH:mm' }}</span>@if (!last) { <span>, </span> } }
                    </span>
                  </span>
                  @if (chosen()?.userId === d.userId) { <i class="ph-fill ph-check-circle text-primary" aria-hidden="true"></i><span class="sr-only">Selected</span> }
                </div>
              </li>
            }
          </ul>
        }
      </div>

      @if (chosen(); as c) {
        <div class="mt-6">
          <h3 class="mb-2 font-medium">3. Pick a time with {{ c.fullName }}</h3>
          @if (loadingSlots()) {
            <div class="flex flex-wrap gap-2" aria-hidden="true">@for (n of [1, 2, 3, 4, 5, 6]; track n) { <div class="skeleton h-9 w-20"></div> }</div>
          } @else if (!slots().length) {
            <p class="rounded-lg border border-dashed border-border p-4 text-sm text-muted-foreground">No free slots left that day. Try another day or another person.</p>
          } @else {
            <div class="flex flex-wrap gap-2" role="group" aria-label="Free times">
              @for (s of slots(); track s.start) {
                <button type="button" class="num" [attr.aria-pressed]="slot()?.start === s.start"
                        [class]="slot()?.start === s.start ? 'bg-primary text-primary-foreground' : ''" (click)="slot.set(s)">{{ s.start | date: 'HH:mm' }}</button>
              }
            </div>
          }
        </div>

        @if (slot()) {
          <div class="mt-6 grid gap-4 sm:max-w-xl">
            <div class="grid gap-2">
              <label for="ty" class="font-medium">4. What is the visit for?</label>
              <select id="ty" (change)="type.set($any($event.target).value)">
                @for (t of types; track t.v) { <option [value]="t.v" [selected]="type() === t.v">{{ t.l }}</option> }
              </select>
            </div>
            <div class="grid gap-2">
              <label for="rs" class="font-medium">Anything you want the clinic to know? <span class="font-normal text-muted-foreground">(optional)</span></label>
              <input id="rs" maxlength="500" [value]="reason()" (input)="reason.set($any($event.target).value)" />
            </div>
            @if (bookError(); as e) { <p role="alert" class="text-sm text-risk-emergent">{{ e }}</p> }
            <div><button type="button" class="bg-primary text-primary-foreground" [disabled]="busy()" (click)="book()">{{ busy() ? 'Booking...' : 'Book appointment' }}</button></div>
          </div>
        }
      }

      @if (success(); as s) {
        <p role="status" class="mt-5 flex items-start gap-2 rounded-lg border border-border bg-accent px-3 py-2 text-sm text-risk-routine"><i class="ph-fill ph-check-circle mt-0.5" aria-hidden="true"></i><span>{{ s }}</span></p>
      }
    </section>

    <section aria-labelledby="mine">
      <h2 id="mine" class="mb-3 text-sm font-medium">My appointments</h2>
      @if (listError(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }
      <ul class="surface divide-y divide-border overflow-hidden">
        @for (a of mine(); track a.id) {
          <li class="flex flex-wrap items-center gap-3 px-5 py-3.5">
            <span class="min-w-0 grow">
              <span class="block font-medium"><span class="num">{{ a.startAt | date: 'EEE d MMM y, HH:mm' }}</span></span>
              <span class="block text-sm text-muted-foreground">{{ typeLabel(a.type) }} with {{ a.practitionerName }}@if (a.reason) { <span>. {{ a.reason }}</span> }</span>
            </span>
            <span class="inline-flex items-center gap-1.5 text-sm" [class]="st(a.status).cls"><i class="ph-fill" [class]="st(a.status).icon" aria-hidden="true"></i>{{ st(a.status).label }}</span>
            @if (a.status === 'BOOKED') {
              @if (confirming() === a.id) {
                <span class="inline-flex items-center gap-2 text-sm">
                  <button type="button" class="bare underline text-risk-emergent" [disabled]="working() === a.id" (click)="cancel(a)">Yes, cancel it</button>
                  <button type="button" class="bare underline" (click)="confirming.set(null)">Keep it</button>
                </span>
              } @else {
                <button type="button" (click)="confirming.set(a.id)" [attr.aria-label]="'Cancel the appointment on ' + (a.startAt | date: 'd MMMM')">Cancel</button>
              }
            }
          </li>
        } @empty {
          <li class="px-5 py-8 text-center text-sm text-muted-foreground">{{ loadingMine() ? 'Loading...' : 'You have no appointments yet. Book one above.' }}</li>
        }
      </ul>
    </section>
  `,
})
export class BookAppointmentPage implements OnInit {
  private readonly roster = inject(RosterApi);
  private readonly api = inject(BookingApi);
  private readonly announcer = inject(LiveAnnouncer);

  protected readonly types = TYPES;
  protected readonly today = dateInput(new Date());

  readonly date = signal(this.today);
  readonly onDuty = signal<OnDuty[]>([]);
  readonly chosen = signal<OnDuty | null>(null);
  readonly slots = signal<Slot[]>([]);
  readonly slot = signal<Slot | null>(null);
  readonly type = signal<VisitType>('OPD');
  readonly reason = signal('');
  readonly loadingDuty = signal(false);
  readonly loadingSlots = signal(false);
  readonly busy = signal(false);
  readonly bookError = signal<string | null>(null);
  readonly success = signal<string | null>(null);

  readonly mine = signal<MyAppointment[]>([]);
  readonly loadingMine = signal(true);
  readonly listError = signal<string | null>(null);
  readonly confirming = signal<string | null>(null);
  readonly working = signal<string | null>(null);

  protected readonly hasDuty = computed(() => this.onDuty().length > 0);
  protected roleLabel = (r: string) => ROLE[r] ?? r;
  protected typeLabel = (t: string) => TYPES.find((x) => x.v === t)?.l ?? t;
  protected st = (s: string) => STATUS[s] ?? STATUS['BOOKED'];

  ngOnInit(): void { this.loadDuty(); this.loadMine(); }

  pickDate(v: string): void {
    if (!v || v < this.today) return;
    this.date.set(v);
    this.chosen.set(null); this.slots.set([]); this.slot.set(null);
    this.success.set(null); this.bookError.set(null);
    this.loadDuty();
  }

  private loadDuty(): void {
    this.loadingDuty.set(true);
    this.roster.onDuty(this.date()).subscribe({
      next: (d) => { this.onDuty.set(d); this.loadingDuty.set(false); },
      error: (e) => { this.onDuty.set([]); this.loadingDuty.set(false); this.bookError.set(problemText(e, 'Could not load who is on duty.')); },
    });
  }

  choose(d: OnDuty): void {
    this.chosen.set(d);
    this.slot.set(null);
    this.bookError.set(null);
    this.success.set(null);
    this.loadingSlots.set(true);
    this.roster.slots(d.userId, this.date()).subscribe({
      next: (s) => { this.slots.set(s); this.loadingSlots.set(false); },
      error: (e) => { this.slots.set([]); this.loadingSlots.set(false); this.bookError.set(problemText(e, 'Could not load the free times.')); },
    });
  }

  book(): void {
    const c = this.chosen(); const s = this.slot();
    if (!c || !s) { this.bookError.set('Choose a person and a time first.'); return; }
    this.busy.set(true);
    this.bookError.set(null);
    this.api.book({ practitionerId: c.userId, start: s.start, end: s.end, type: this.type(), reason: this.reason().trim() || null }).subscribe({
      next: (a) => {
        this.busy.set(false);
        this.success.set(`Booked with ${c.fullName} on ${new Date(a.startAt).toLocaleString(undefined, { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' })}.`);
        void this.announcer.announce('Appointment booked');
        this.slot.set(null); this.reason.set('');
        this.choose(c); // refresh free times so the taken one disappears
        this.loadMine();
      },
      error: (e) => {
        this.busy.set(false);
        this.bookError.set(problemText(e, 'Could not book this time. Please pick another.'));
        this.choose(c);
      },
    });
  }

  private loadMine(): void {
    this.api.mine().subscribe({
      next: (r) => { this.mine.set([...r].sort((a, b) => b.startAt.localeCompare(a.startAt))); this.loadingMine.set(false); this.listError.set(null); },
      error: (e) => { this.loadingMine.set(false); this.listError.set(problemText(e, 'Could not load your appointments.')); },
    });
  }

  cancel(a: MyAppointment): void {
    this.working.set(a.id);
    this.api.cancel(a.id).subscribe({
      next: () => { this.working.set(null); this.confirming.set(null); void this.announcer.announce('Appointment cancelled'); this.loadMine(); if (this.chosen()) this.choose(this.chosen()!); },
      error: (e) => { this.working.set(null); this.confirming.set(null); this.listError.set(problemText(e, 'Could not cancel this appointment.')); this.loadMine(); },
    });
  }
}
