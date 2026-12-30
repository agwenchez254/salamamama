import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthStore } from '../../core/auth.store';
import { problemText } from '../patients/patients.api';
import { OffDay, OnDuty, Practitioner, RosterApi, Shift } from './roster.api';

const DAYS = [
  { n: 1, short: 'Mon', long: 'Monday' }, { n: 2, short: 'Tue', long: 'Tuesday' }, { n: 3, short: 'Wed', long: 'Wednesday' },
  { n: 4, short: 'Thu', long: 'Thursday' }, { n: 5, short: 'Fri', long: 'Friday' }, { n: 6, short: 'Sat', long: 'Saturday' }, { n: 7, short: 'Sun', long: 'Sunday' },
];
const ROLE: Record<string, string> = { OB_GYN: 'Doctor', MIDWIFE: 'Midwife', NURSE: 'Nurse' };
const pad = (n: number) => String(n).padStart(2, '0');
const dateInput = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const hm = (t: string) => t.slice(0, 5);

/** Weekly duty roster. Everyone on the clinical team can read it; only an administrator can change it. */
@Component({
  selector: 'ul-roster',
  imports: [ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="mb-1 text-2xl font-semibold">Duty roster</h1>
    <p class="mb-5 text-sm text-muted-foreground">
      The usual weekly hours of each clinician. Patients can only book a doctor during these hours, and not on days off.
      @if (!isAdmin()) { <span>You can view the roster. An administrator keeps it up to date.</span> }
    </p>

    <section class="surface mb-6 p-5" aria-labelledby="od">
      <h2 id="od" class="mb-3 text-sm font-medium">On duty today</h2>
      @if (onDuty().length) {
        <ul class="flex flex-wrap gap-2">
          @for (d of onDuty(); track d.userId) {
            <li class="rounded-lg border border-border bg-accent px-3 py-2 text-sm">
              <span class="font-medium">{{ d.fullName }}</span> <span class="text-muted-foreground">{{ roleLabel(d.role) }}</span>
              @for (w of d.windows; track w.start) { <span class="num ml-2">{{ w.start | date: 'HH:mm' }} to {{ w.end | date: 'HH:mm' }}</span> }
            </li>
          }
        </ul>
      } @else {
        <p class="text-sm text-muted-foreground">{{ loading() ? 'Loading...' : 'No one is rostered for today.' }}</p>
      }
    </section>

    @if (error(); as e) { <p role="alert" class="mb-3 text-risk-emergent">{{ e }}</p> }

    <section aria-labelledby="wk" class="mb-8">
      <h2 id="wk" class="mb-3 text-sm font-medium">Weekly shifts</h2>
      <div class="overflow-x-auto rounded-lg border border-border bg-card">
        <table class="w-full min-w-[56rem] text-left text-sm">
          <caption class="sr-only">Weekly duty shifts for each clinician</caption>
          <thead class="bg-muted"><tr>
            <th scope="col" class="p-3">Clinician</th>
            @for (d of days; track d.n) { <th scope="col" class="p-3">{{ d.short }}</th> }
          </tr></thead>
          <tbody>
            @for (p of practitioners(); track p.id) {
              <tr class="border-t border-border align-top">
                <th scope="row" class="p-3 font-normal">
                  <span class="block font-medium">{{ p.fullName }}</span>
                  <span class="block text-xs text-muted-foreground">{{ roleLabel(p.role) }}</span>
                  @if (isAdmin()) {
                    <button type="button" class="mt-2 text-xs" (click)="toggleAdd(p.id)" [attr.aria-expanded]="adding() === p.id" [attr.aria-label]="'Add a shift for ' + p.fullName"><i class="ph ph-plus" aria-hidden="true"></i> Add shift</button>
                  }
                </th>
                @for (d of days; track d.n) {
                  <td class="p-3">
                    @for (s of cell(p.id, d.n); track s.id) {
                      <div class="mb-1 flex items-center gap-1">
                        <span class="num whitespace-nowrap">{{ hm(s.startTime) }} - {{ hm(s.endTime) }}</span>
                        @if (isAdmin()) {
                          @if (confirming() === s.id) {
                            <button type="button" class="bare text-xs underline text-risk-emergent" (click)="removeShift(s)" aria-label="Confirm removing this shift">Remove</button>
                            <button type="button" class="bare text-xs underline" (click)="confirming.set(null)">Keep</button>
                          } @else {
                            <button type="button" class="bare grid size-6 place-items-center rounded text-muted-foreground hover:text-foreground" (click)="confirming.set(s.id)" [attr.aria-label]="'Remove ' + d.long + ' shift ' + hm(s.startTime) + ' to ' + hm(s.endTime) + ' for ' + p.fullName"><i class="ph ph-x" aria-hidden="true"></i></button>
                          }
                        }
                      </div>
                    } @empty { <span class="text-muted-foreground">Off</span> }
                  </td>
                }
              </tr>
              @if (adding() === p.id) {
                <tr class="bg-muted/40"><td colspan="8" class="p-3">
                  <form [formGroup]="shiftForm" (ngSubmit)="addShift(p)" class="flex flex-wrap items-end gap-3" novalidate>
                    <div class="grid gap-1"><label for="sd" class="text-sm font-medium">Day</label>
                      <select id="sd" formControlName="dayOfWeek">@for (d of days; track d.n) { <option [value]="d.n">{{ d.long }}</option> }</select></div>
                    <div class="grid gap-1"><label for="ss" class="text-sm font-medium">Starts</label><input id="ss" type="time" formControlName="startTime" /></div>
                    <div class="grid gap-1"><label for="se" class="text-sm font-medium">Ends</label><input id="se" type="time" formControlName="endTime" /></div>
                    <button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">{{ busy() ? 'Saving...' : 'Save shift' }}</button>
                    <button type="button" class="bare text-sm underline" (click)="adding.set(null)">Cancel</button>
                    @if (shiftError(); as e) { <p role="alert" class="basis-full text-sm text-risk-emergent">{{ e }}</p> }
                  </form>
                </td></tr>
              }
            } @empty {
              <tr><td colspan="8" class="p-6 text-center text-muted-foreground">{{ loading() ? 'Loading...' : 'No clinical staff found for this facility.' }}</td></tr>
            }
          </tbody>
        </table>
      </div>
    </section>

    <section aria-labelledby="off">
      <h2 id="off" class="mb-3 text-sm font-medium">Days off</h2>
      @if (isAdmin()) {
        <form [formGroup]="offForm" (ngSubmit)="addOff()" class="surface mb-4 flex flex-wrap items-end gap-3 p-4" novalidate>
          <div class="grid gap-1"><label for="op" class="text-sm font-medium">Clinician</label>
            <select id="op" formControlName="userId"><option value="">Choose a clinician</option>@for (p of practitioners(); track p.id) { <option [value]="p.id">{{ p.fullName }}</option> }</select></div>
          <div class="grid gap-1"><label for="od2" class="text-sm font-medium">Date</label><input id="od2" type="date" formControlName="offDate" /></div>
          <div class="grid gap-1"><label for="or" class="text-sm font-medium">Reason <span class="font-normal text-muted-foreground">(optional)</span></label><input id="or" formControlName="reason" maxlength="200" /></div>
          <button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">Add day off</button>
          @if (offError(); as e) { <p role="alert" class="basis-full text-sm text-risk-emergent">{{ e }}</p> }
        </form>
      }
      <div class="overflow-x-auto rounded-lg border border-border bg-card">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Upcoming days off</caption>
          <thead class="bg-muted"><tr><th scope="col" class="p-3">Date</th><th scope="col" class="p-3">Clinician</th><th scope="col" class="p-3">Reason</th>@if (isAdmin()) { <th scope="col" class="p-3"><span class="sr-only">Remove</span></th> }</tr></thead>
          <tbody>
            @for (o of offDays(); track o.id) {
              <tr class="border-t border-border">
                <td class="p-3 whitespace-nowrap"><span class="num">{{ o.offDate | date: 'EEE d MMM y' }}</span></td>
                <td class="p-3">{{ o.fullName }}</td>
                <td class="p-3 text-muted-foreground">{{ o.reason || 'No reason given' }}</td>
                @if (isAdmin()) {
                  <td class="p-3 text-right">
                    @if (confirmingOff() === o.id) {
                      <button type="button" class="bare text-sm underline text-risk-emergent" (click)="removeOff(o)">Remove</button>
                      <button type="button" class="bare ml-2 text-sm underline" (click)="confirmingOff.set(null)">Keep</button>
                    } @else {
                      <button type="button" (click)="confirmingOff.set(o.id)" [attr.aria-label]="'Remove day off for ' + o.fullName + ' on ' + o.offDate">Remove</button>
                    }
                  </td>
                }
              </tr>
            } @empty { <tr><td [attr.colspan]="isAdmin() ? 4 : 3" class="p-6 text-center text-muted-foreground">{{ loading() ? 'Loading...' : 'No days off in the next two months.' }}</td></tr> }
          </tbody>
        </table>
      </div>
    </section>
  `,
})
export class RosterPage implements OnInit {
  private readonly api = inject(RosterApi);
  private readonly auth = inject(AuthStore);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly days = DAYS;
  protected readonly hm = hm;
  protected readonly isAdmin = computed(() => this.auth.hasAnyRole('ADMIN'));

  readonly practitioners = signal<Practitioner[]>([]);
  readonly shifts = signal<Shift[]>([]);
  readonly offDays = signal<OffDay[]>([]);
  readonly onDuty = signal<OnDuty[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);

  readonly adding = signal<string | null>(null);
  readonly confirming = signal<string | null>(null);
  readonly confirmingOff = signal<string | null>(null);
  readonly shiftError = signal<string | null>(null);
  readonly offError = signal<string | null>(null);

  readonly shiftForm = this.fb.group({ dayOfWeek: ['1'], startTime: ['08:00', Validators.required], endTime: ['17:00', Validators.required] });
  readonly offForm = this.fb.group({ userId: ['', Validators.required], offDate: [dateInput(new Date()), Validators.required], reason: [''] });

  private readonly byPerson = computed(() => {
    const m = new Map<string, Shift[]>();
    for (const s of this.shifts()) { const k = `${s.userId}:${s.dayOfWeek}`; m.set(k, [...(m.get(k) ?? []), s]); }
    for (const v of m.values()) v.sort((a, b) => a.startTime.localeCompare(b.startTime));
    return m;
  });

  protected roleLabel = (r: string) => ROLE[r] ?? r;
  protected cell(userId: string, day: number): Shift[] { return this.byPerson().get(`${userId}:${day}`) ?? []; }

  ngOnInit(): void { this.load(); }

  load(): void {
    this.loading.set(true);
    const today = new Date();
    const to = new Date(today.getTime() + 60 * 86_400_000);
    this.api.practitioners().subscribe({ next: (p) => this.practitioners.set(p), error: (e) => this.error.set(problemText(e, 'Could not load the clinical staff.')) });
    this.api.shifts().subscribe({
      next: (s) => { this.shifts.set(s); this.loading.set(false); },
      error: (e) => { this.loading.set(false); this.error.set(problemText(e, 'Could not load the roster.')); },
    });
    this.api.offDays(dateInput(today), dateInput(to)).subscribe({ next: (o) => this.offDays.set([...o].sort((a, b) => a.offDate.localeCompare(b.offDate))), error: () => this.offDays.set([]) });
    this.api.onDuty(dateInput(today)).subscribe({ next: (d) => this.onDuty.set(d), error: () => this.onDuty.set([]) });
  }

  protected toggleAdd(userId: string): void {
    this.shiftError.set(null);
    this.adding.set(this.adding() === userId ? null : userId);
  }

  addShift(p: Practitioner): void {
    const v = this.shiftForm.getRawValue();
    if (!v.startTime || !v.endTime || v.endTime <= v.startTime) { this.shiftError.set('The shift must end after it starts.'); return; }
    this.busy.set(true);
    this.shiftError.set(null);
    this.api.addShift({ userId: p.id, dayOfWeek: Number(v.dayOfWeek), startTime: v.startTime, endTime: v.endTime }).subscribe({
      next: (s) => { this.busy.set(false); this.shifts.set([...this.shifts(), s]); this.adding.set(null); void this.announcer.announce('Shift added'); this.refreshToday(); },
      error: (e) => { this.busy.set(false); this.shiftError.set(problemText(e, 'Could not save the shift.')); },
    });
  }

  removeShift(s: Shift): void {
    this.api.removeShift(s.id).subscribe({
      next: () => { this.confirming.set(null); this.shifts.set(this.shifts().filter((x) => x.id !== s.id)); void this.announcer.announce('Shift removed'); this.refreshToday(); },
      error: (e) => { this.confirming.set(null); this.error.set(problemText(e, 'Could not remove the shift.')); },
    });
  }

  addOff(): void {
    const v = this.offForm.getRawValue();
    if (!v.userId || !v.offDate) { this.offError.set('Choose a clinician and a date.'); return; }
    this.busy.set(true);
    this.offError.set(null);
    this.api.addOffDay({ userId: v.userId, offDate: v.offDate, reason: v.reason.trim() || null }).subscribe({
      next: (o) => {
        this.busy.set(false);
        this.offDays.set([...this.offDays(), o].sort((a, b) => a.offDate.localeCompare(b.offDate)));
        this.offForm.controls.reason.reset('');
        void this.announcer.announce('Day off added');
        this.refreshToday();
      },
      error: (e) => { this.busy.set(false); this.offError.set(problemText(e, 'Could not save the day off.')); },
    });
  }

  removeOff(o: OffDay): void {
    this.api.removeOffDay(o.id).subscribe({
      next: () => { this.confirmingOff.set(null); this.offDays.set(this.offDays().filter((x) => x.id !== o.id)); void this.announcer.announce('Day off removed'); this.refreshToday(); },
      error: (e) => { this.confirmingOff.set(null); this.error.set(problemText(e, 'Could not remove the day off.')); },
    });
  }

  private refreshToday(): void { this.api.onDuty(dateInput(new Date())).subscribe({ next: (d) => this.onDuty.set(d), error: () => undefined }); }
}
