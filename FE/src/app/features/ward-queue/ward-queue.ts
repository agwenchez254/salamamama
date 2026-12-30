import { LiveAnnouncer } from '@angular/cdk/a11y';
import { HttpClient, HttpParams } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { AuthStore } from '../../core/auth.store';
import { API_BASE } from '../../core/environment';
import { Bed, PatientsApi, Ward, problemText } from '../patients/patients.api';
import { PageResponse, QueueItem } from '../../core/models';

type SortKey = 'priority' | 'startedAt' | 'patientName';

/** Priority is shown as text + icon + colour so it never depends on colour alone. Labels follow a 1 (most urgent) to 5 scale. */
const PRIORITY: Record<number, { label: string; icon: string; cls: string }> = {
  1: { label: 'Immediate', icon: 'ph-siren', cls: 'text-risk-emergent' },
  2: { label: 'Very urgent', icon: 'ph-warning', cls: 'text-risk-urgent' },
  3: { label: 'Urgent', icon: 'ph-warning-diamond', cls: 'text-risk-elevated' },
  4: { label: 'Standard', icon: 'ph-check-circle', cls: 'text-risk-routine' },
  5: { label: 'Non-urgent', icon: 'ph-circle', cls: 'text-muted-foreground' },
};

@Component({
  selector: 'ul-ward-queue',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-1">Ward queue</h1>
    <p class="text-sm text-muted-foreground mb-4">Sorted by {{ sortLabel() }}. Sorting and paging are done by the server.</p>

    <div class="flex flex-wrap items-center gap-3 mb-3">
      <label for="sort" class="text-sm font-medium">Sort by</label>
      <select id="sort" class="rounded-md border border-border px-2 py-1" (change)="setSort($any($event.target).value)">
        <option value="priority">Priority</option>
        <option value="startedAt">Waiting time</option>
        <option value="patientName">Patient name</option>
      </select>
      <button type="button" class="rounded-md border border-border px-3 py-1" (click)="load()">Refresh</button>
    </div>

    @if (error(); as e) { <p role="alert" class="text-risk-emergent mb-2">{{ e }}</p> }

    <div class="overflow-x-auto rounded-lg border border-border bg-card">
      <table class="w-full text-left text-sm">
        <caption class="sr-only">Patients waiting, most urgent first when sorted by priority</caption>
        <thead class="bg-muted">
          <tr>
            <th scope="col" class="p-3">Priority</th><th scope="col" class="p-3">Patient</th><th scope="col" class="p-3">MRN</th>
            <th scope="col" class="p-3">Complaint</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Waiting</th>
            @if (canAct()) { <th scope="col" class="p-3 text-right">Action</th> }
          </tr>
        </thead>
        <tbody>
          @for (row of rows(); track row.encounterId) {
            <tr class="border-t border-border">
              <td class="p-3 font-medium" [class]="p(row.priority).cls"><i class="ph-fill align-[-2px]" [class]="p(row.priority).icon" aria-hidden="true"></i> {{ p(row.priority).label }}</td>
              <th scope="row" class="p-3 font-normal">{{ row.patientName }}</th>
              <td class="p-3">{{ row.mrn }}</td>
              <td class="p-3">{{ row.chiefComplaint ?? '—' }}</td>
              <td class="p-3">{{ row.status }}</td>
              <td class="p-3 num">{{ row.waitMinutes }} min</td>
              @if (canAct()) {
                <td class="p-3 text-right whitespace-nowrap">
                  @if (row.status === 'ARRIVED' || row.status === 'TRIAGED') {
                    <button type="button" (click)="toggle('triage', row)" [attr.aria-expanded]="panelIs('triage', row)"
                            [attr.aria-label]="'Triage ' + row.patientName">{{ row.status === 'ARRIVED' ? 'Triage' : 'Re-triage' }}</button>
                    <button type="button" class="ml-1" (click)="start(row)" [attr.aria-label]="'Start seeing ' + row.patientName" [disabled]="busyId() === row.encounterId">Start</button>
                  }
                  <button type="button" class="ml-1" (click)="toggle('admit', row)" [attr.aria-expanded]="panelIs('admit', row)" [attr.aria-label]="'Admit ' + row.patientName + ' to a bed'">Admit</button>
                  <button type="button" class="ml-1" (click)="toggle('discharge', row)" [attr.aria-expanded]="panelIs('discharge', row)" [attr.aria-label]="'Discharge ' + row.patientName">Discharge</button>
                </td>
              }
            </tr>
            @if (panelIs('admit', row)) {
              <tr class="bg-muted/40">
                <td [attr.colspan]="7" class="p-3">
                  <form class="flex flex-wrap items-end gap-3" (submit)="$event.preventDefault(); admit(row)">
                    <div class="grid gap-1">
                      <label [attr.for]="'aw-' + row.encounterId" class="text-sm font-medium">Ward</label>
                      <select [id]="'aw-' + row.encounterId" (change)="pickWard($any($event.target).value)">
                        <option value="">Choose a ward</option>
                        @for (w of wards(); track w.id) { <option [value]="w.id" [selected]="w.id === admitWard()">{{ w.name }}</option> }
                      </select>
                    </div>
                    <div class="grid gap-1">
                      <label [attr.for]="'ab-' + row.encounterId" class="text-sm font-medium">Bed</label>
                      <select [id]="'ab-' + row.encounterId" [disabled]="!admitWard()" (change)="admitBed.set($any($event.target).value)">
                        <option value="">{{ !admitWard() ? 'Choose a ward first' : bedsLoading() ? 'Loading beds...' : beds().length ? 'Choose a free bed' : 'No free beds in this ward' }}</option>
                        @for (b of beds(); track b.id) { <option [value]="b.id">{{ b.label }}</option> }
                      </select>
                    </div>
                    <button type="submit" class="bg-primary text-primary-foreground" [disabled]="!admitBed() || busyId() === row.encounterId">Admit to bed</button>
                    <button type="button" class="bare text-sm text-muted-foreground underline" (click)="closePanel()">Cancel</button>
                  </form>
                  <p class="mt-2 text-xs text-muted-foreground">The visit becomes an inpatient stay. If someone else takes the bed first, you will be asked to pick another.</p>
                </td>
              </tr>
            }
            @if (panelIs('discharge', row)) {
              <tr class="bg-muted/40">
                <td [attr.colspan]="7" class="p-3">
                  <div class="flex flex-wrap items-center gap-3">
                    <p class="text-sm"><span class="font-medium">Discharge {{ row.patientName }}?</span> This ends the visit and frees any bed. It cannot be undone. A draft invoice is opened for billing automatically.</p>
                    <button type="button" class="ml-auto bg-primary text-primary-foreground" (click)="discharge(row)" [disabled]="busyId() === row.encounterId">Yes, discharge</button>
                    <button type="button" class="bare text-sm text-muted-foreground underline" (click)="closePanel()">Keep in queue</button>
                  </div>
                </td>
              </tr>
            }
            @if (panelIs('triage', row)) {
              <tr class="bg-muted/40">
                <td [attr.colspan]="canAct() ? 7 : 6" class="p-3">
                  <fieldset class="flex flex-wrap items-center gap-2">
                    <legend class="sr-only">Set priority for {{ row.patientName }}</legend>
                    <span class="mr-1 text-sm font-medium">Priority</span>
                    @for (n of levels; track n) {
                      <button type="button" (click)="setPriority(row, n)" [disabled]="busyId() === row.encounterId" [class]="p(n).cls"
                              [attr.aria-label]="p(n).label + ' (' + n + ')'"><i class="ph-fill" [class]="p(n).icon" aria-hidden="true"></i> {{ n }} {{ p(n).label }}</button>
                    }
                    <button type="button" class="bare ml-auto text-sm text-muted-foreground underline" (click)="closePanel()">Cancel</button>
                  </fieldset>
                </td>
              </tr>
            }
          } @empty {
            <tr><td [attr.colspan]="canAct() ? 7 : 6" class="p-6 text-center text-muted-foreground">{{ loading() ? 'Loading…' : 'No patients waiting.' }}</td></tr>
          }
        </tbody>
      </table>
    </div>

    <nav aria-label="Pagination" class="mt-3 flex items-center gap-3">
      <button type="button" class="rounded-md border border-border px-3 py-1 disabled:opacity-50" [disabled]="page() === 0" (click)="go(page() - 1)">Previous</button>
      <span>Page {{ page() + 1 }} of {{ Math.max(totalPages(), 1) }}</span>
      <button type="button" class="rounded-md border border-border px-3 py-1 disabled:opacity-50" [disabled]="page() + 1 >= totalPages()" (click)="go(page() + 1)">Next</button>
    </nav>
  `,
})
export class WardQueuePage implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly Math = Math;

  readonly rows = signal<QueueItem[]>([]);
  readonly page = signal(0);
  readonly totalPages = signal(0);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  private sort = signal<SortKey>('priority');
  private lastCriticalIds = new Set<string>();

  private readonly auth = inject(AuthStore);
  private readonly patientsApi = inject(PatientsApi);
  /** Triage and start are clinician actions; the server enforces the same rule. */
  protected readonly canAct = computed(() => this.auth.hasAnyRole('OB_GYN', 'MIDWIFE', 'NURSE'));
  protected readonly levels = [1, 2, 3, 4, 5];
  /** One inline panel open at a time: which action and for which encounter. */
  readonly panel = signal<{ kind: 'triage' | 'admit' | 'discharge'; id: string } | null>(null);
  readonly busyId = signal<string | null>(null);
  readonly wards = signal<Ward[]>([]);
  readonly beds = signal<Bed[]>([]);
  readonly bedsLoading = signal(false);
  readonly admitWard = signal('');
  readonly admitBed = signal('');

  protected p = (n: number) => PRIORITY[n] ?? PRIORITY[5];
  protected panelIs(kind: 'triage' | 'admit' | 'discharge', row: QueueItem): boolean { const x = this.panel(); return x?.kind === kind && x.id === row.encounterId; }

  protected toggle(kind: 'triage' | 'admit' | 'discharge', row: QueueItem): void {
    if (this.panelIs(kind, row)) { this.closePanel(); return; }
    this.panel.set({ kind, id: row.encounterId });
    if (kind === 'admit') {
      this.admitBed.set('');
      this.beds.set([]);
      if (!this.wards().length) this.patientsApi.wards().subscribe({ next: (w) => this.wards.set(w), error: () => this.wards.set([]) });
      this.admitWard.set('');
      if (row.wardId) this.pickWard(row.wardId);
    }
  }
  protected closePanel(): void { this.panel.set(null); }

  protected pickWard(wardId: string): void {
    this.admitWard.set(wardId);
    this.admitBed.set('');
    this.beds.set([]);
    if (!wardId) return;
    this.bedsLoading.set(true);
    this.patientsApi.freeBeds(wardId).subscribe({
      next: (b) => { this.beds.set(b); this.bedsLoading.set(false); },
      error: (e) => { this.bedsLoading.set(false); this.error.set(problemText(e, 'Could not load free beds.')); },
    });
  }

  admit(row: QueueItem): void {
    if (!this.admitWard() || !this.admitBed()) return;
    const ward = this.wards().find((w) => w.id === this.admitWard())?.name ?? 'the ward';
    const bed = this.beds().find((b) => b.id === this.admitBed())?.label ?? '';
    this.act(row, this.patientsApi.admit(row.encounterId, this.admitWard(), this.admitBed()), `${row.patientName} admitted to ${ward} ${bed}`, () => { if (this.admitWard()) this.pickWard(this.admitWard()); });
  }
  discharge(row: QueueItem): void { this.act(row, this.patientsApi.close(row.encounterId), `${row.patientName} discharged`); }

  setPriority(row: QueueItem, priority: number): void {
    this.act(row, this.patientsApi.triage(row.encounterId, priority), `${row.patientName} triaged as ${PRIORITY[priority].label}`);
  }
  start(row: QueueItem): void { this.act(row, this.patientsApi.start(row.encounterId), `Started seeing ${row.patientName}`); }

  private act(row: QueueItem, call: Observable<unknown>, done: string, onFail?: () => void): void {
    this.busyId.set(row.encounterId);
    call.subscribe({
      next: () => { this.busyId.set(null); this.panel.set(null); this.error.set(null); void this.announcer.announce(done); this.load(true); },
      // A 409 means someone else already moved this patient on (or took the bed): refresh instead of leaving a stale row.
      error: (e) => { this.busyId.set(null); this.error.set(problemText(e, 'Could not update this patient.')); onFail?.(); this.load(true); },
    });
  }
  protected sortLabel = () => ({ priority: 'priority', startedAt: 'waiting time', patientName: 'patient name' })[this.sort()];

  ngOnInit(): void {
    this.load();
    const t = setInterval(() => this.load(true), 30_000);   // gentle auto-refresh; announces only NEW critical patients
    this.destroyRef.onDestroy(() => clearInterval(t));
  }

  setSort(s: SortKey): void { this.sort.set(s); this.page.set(0); this.load(); void this.announcer.announce(`Sorted by ${this.sortLabel()}`); }
  go(n: number): void { this.page.set(n); this.load(); }

  load(background = false): void {
    if (!background) this.loading.set(true);
    // 'startedAt,asc' = oldest arrival first = longest wait first.
    const params = new HttpParams().set('sort', `${this.sort()},asc`).set('page', this.page()).set('size', 20);
    this.http.get<PageResponse<QueueItem>>(`${API_BASE}/api/v1/encounters/queue`, { params }).subscribe({
      next: (r) => {
        this.rows.set(r.items);
        this.totalPages.set(r.totalPages);
        this.error.set(null);
        this.loading.set(false);
        const critical = new Set(r.items.filter((i) => i.priority <= 2).map((i) => i.encounterId));
        const fresh = r.items.filter((i) => critical.has(i.encounterId) && !this.lastCriticalIds.has(i.encounterId));
        if (background && fresh.length) void this.announcer.announce(`${fresh.length} new urgent patient${fresh.length > 1 ? 's' : ''} in the queue`, 'assertive');
        this.lastCriticalIds = critical;
      },
      error: (e) => {
        this.loading.set(false);
        this.error.set(e.status === 403 ? 'You do not have access to the ward queue.' : 'Could not load the queue.');
      },
    });
  }
}
