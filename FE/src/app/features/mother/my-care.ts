import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { forkJoin } from 'rxjs';
import { AuthStore } from '../../core/auth.store';
import { problemText } from '../patients/patients.api';
import { MotherApi, MyAncVisit, MyDelivery, MyDetails, MyEpisode, MyImmunization, MyPostpartumVisit } from './mother.api';

interface Visit { id: string; title: string; when: string; status: 'booked' | 'done' | 'late' | 'missed' | 'cancelled'; }

const STATE_WORDS: Record<Visit['status'], { label: string; icon: string; cls: string }> = {
  booked: { label: 'Booked', icon: 'ph-calendar-check', cls: 'text-primary' },
  done: { label: 'Done', icon: 'ph-check-circle', cls: 'text-risk-routine' },
  late: { label: 'Overdue, please contact your clinic', icon: 'ph-warning', cls: 'text-risk-urgent' },
  missed: { label: 'Missed, please contact your clinic', icon: 'ph-warning', cls: 'text-risk-urgent' },
  cancelled: { label: 'Cancelled', icon: 'ph-x-circle', cls: 'text-muted-foreground' },
};

const EPISODE_WORDS: Record<string, string> = {
  ACTIVE: 'Your pregnancy care is in progress.',
  DELIVERED: 'Your baby has been born. Your check-ups after birth are continuing.',
  CLOSED: 'Your care for this pregnancy is complete.',
  TERMINATED: 'Care for this pregnancy has ended.',
};

const DANGER_SIGNS = ['Severe headache that does not go away', 'Blurred vision or seeing spots', 'Heavy bleeding', 'Fits or fainting', 'Fever or feeling very unwell', 'Your baby moving much less than usual', 'Swollen face or hands, or pain in the upper tummy'];

function human(s: string): string { const t = s.toLowerCase().replace(/_/g, ' '); return t.charAt(0).toUpperCase() + t.slice(1); }

/** Mother's portal. Read only, plain language, and deliberately free of clinical scores, alerts and risk labels. */
@Component({
  selector: 'ul-my-care',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!patientId()) {
      <div class="surface mx-auto mt-8 max-w-lg p-8 text-center">
        <i class="ph ph-link-break text-3xl text-muted-foreground" aria-hidden="true"></i>
        <h1 class="mt-3 text-xl font-semibold">Your account is not linked yet</h1>
        <p class="mt-2 text-sm text-muted-foreground">Please ask your clinic to connect this account to your patient record. Then your care details will appear here.</p>
      </div>
    } @else if (error(); as e) {
      <p role="alert" class="text-risk-emergent">{{ e }}</p>
    } @else if (me(); as m) {
      <header class="mb-6">
        <h1 class="text-2xl font-semibold">Hello, {{ m.givenName }}</h1>
        <p class="text-sm text-muted-foreground">Here is a simple view of your care. Your clinic team has the full record.</p>
      </header>

      <div class="grid items-start gap-6 lg:grid-cols-[1.2fr_1fr] lg:gap-8">
        <div class="space-y-6">
          @if (episode(); as ep) {
            <section class="surface p-5" aria-labelledby="preg">
              <h2 id="preg" class="mb-3 text-sm font-medium">Your pregnancy</h2>
              <p class="text-sm">{{ episodeWords(ep) }}</p>
              <dl class="mt-4 grid grid-cols-2 gap-4 text-sm">
                <div><dt class="text-muted-foreground">Due date</dt><dd class="mt-0.5 text-lg font-semibold">{{ ep.edd | date: 'd MMMM y' }}</dd></div>
                @if (ep.status === 'ACTIVE') {
                  <div><dt class="text-muted-foreground">Weeks pregnant</dt><dd class="mt-0.5 text-lg font-semibold num">{{ weeks(ep) }}</dd></div>
                }
                @if (delivery(); as d) {
                  <div><dt class="text-muted-foreground">Baby born</dt><dd class="mt-0.5 text-lg font-semibold">{{ d.deliveredAt | date: 'd MMMM y' }}</dd></div>
                }
              </dl>
            </section>
          }

          @if (next(); as n) {
            <section class="surface border-primary/30 bg-accent p-5" aria-labelledby="nxt">
              <h2 id="nxt" class="flex items-center gap-2 text-sm font-medium"><i class="ph-fill ph-calendar-check text-primary" aria-hidden="true"></i>Your next visit</h2>
              <p class="mt-2 text-lg font-semibold">{{ n.title }}</p>
              <p class="text-sm text-muted-foreground">{{ n.when | date: 'EEEE, d MMMM y' }}</p>
            </section>
          }

          <section class="surface p-5" aria-labelledby="vis">
            <h2 id="vis" class="mb-3 text-sm font-medium">Your visits</h2>
            <ul class="divide-y divide-border text-sm">
              @for (v of visits(); track v.id) {
                <li class="flex items-center justify-between gap-3 py-2.5">
                  <span>{{ v.title }}<span class="block text-xs text-muted-foreground">{{ v.when | date: 'd MMMM y' }}</span></span>
                  <span class="inline-flex items-center gap-1.5 text-right text-xs" [class]="state(v).cls"><i class="ph-fill" [class]="state(v).icon" aria-hidden="true"></i>{{ state(v).label }}</span>
                </li>
              } @empty { <li class="py-3 text-muted-foreground">No visits are booked yet.</li> }
            </ul>
          </section>

          <section class="surface p-5" aria-labelledby="imm">
            <h2 id="imm" class="mb-3 text-sm font-medium">Vaccines</h2>
            <ul class="divide-y divide-border text-sm">
              @for (i of immunizations(); track i.id) {
                <li class="flex items-center justify-between gap-3 py-2.5">
                  <span>{{ vaccine(i) }}<span class="block text-xs text-muted-foreground">Dose {{ i.doseNumber }} · @if (i.administeredAt) { given {{ i.administeredAt | date: 'd MMM y' }} } @else { due {{ i.dueDate | date: 'd MMM y' }} }</span></span>
                  <span class="inline-flex items-center gap-1.5 text-xs" [class]="imm(i).cls"><i class="ph-fill" [class]="imm(i).icon" aria-hidden="true"></i>{{ imm(i).label }}</span>
                </li>
              } @empty { <li class="py-3 text-muted-foreground">No vaccines are listed yet.</li> }
            </ul>
          </section>
        </div>

        <aside class="surface border-risk-urgent/30 bg-risk-urgent/5 p-5 lg:sticky lg:top-6" aria-labelledby="help">
          <h2 id="help" class="flex items-center gap-2 text-base font-semibold text-risk-urgent"><i class="ph-fill ph-siren" aria-hidden="true"></i>When to get help now</h2>
          <p class="mt-2 text-sm">If you notice any of these, go to the nearest health facility straight away, or call your clinic. Do not wait for your next visit.</p>
          <ul class="mt-3 space-y-2 text-sm">
            @for (s of dangerSigns; track s) { <li class="flex gap-2"><i class="ph-fill ph-warning-circle mt-0.5 shrink-0 text-risk-urgent" aria-hidden="true"></i>{{ s }}</li> }
          </ul>
        </aside>
      </div>
    } @else {
      <div class="space-y-3" aria-hidden="true"><div class="skeleton h-10 w-64"></div><div class="skeleton h-40 w-full"></div><div class="skeleton h-40 w-full"></div></div>
    }
  `,
})
export class MyCarePage implements OnInit {
  private readonly api = inject(MotherApi);
  private readonly auth = inject(AuthStore);

  protected readonly dangerSigns = DANGER_SIGNS;
  protected readonly patientId = computed(() => this.auth.user()?.patientId ?? null);

  readonly me = signal<MyDetails | null>(null);
  readonly episode = signal<MyEpisode | null>(null);
  readonly delivery = signal<MyDelivery | null>(null);
  readonly immunizations = signal<MyImmunization[]>([]);
  readonly visits = signal<Visit[]>([]);
  readonly error = signal<string | null>(null);

  /** Earliest visit that is still booked. */
  readonly next = computed(() => {
    const booked = this.visits().filter((v) => v.status === 'booked').sort((a, b) => a.when.localeCompare(b.when));
    return booked[0] ?? null;
  });

  ngOnInit(): void {
    const id = this.patientId();
    if (!id) return;
    this.api.me(id).subscribe({ next: (m) => this.me.set(m), error: (e) => this.error.set(problemText(e, 'Could not load your details.')) });
    this.api.immunizations(id).subscribe({ next: (r) => this.immunizations.set(r), error: () => this.immunizations.set([]) });
    this.api.episodes(id).subscribe({
      next: (list) => {
        // Prefer a pregnancy that is still in progress, then one with follow-up ongoing, otherwise the most recent.
        const ep = list.find((x) => x.status === 'ACTIVE') ?? list.find((x) => x.status === 'DELIVERED') ?? list[list.length - 1] ?? null;
        this.episode.set(ep);
        if (ep) this.loadEpisode(ep.id);
      },
      error: () => this.episode.set(null),
    });
  }

  private loadEpisode(id: string): void {
    forkJoin({ anc: this.api.anc(id), pp: this.api.postpartum(id), delivery: this.api.delivery(id) }).subscribe({
      next: (r) => { this.delivery.set(r.delivery); this.visits.set([...r.anc.map((a) => this.fromAnc(a)), ...r.pp.map((p) => this.fromPostpartum(p))].sort((a, b) => a.when.localeCompare(b.when))); },
      error: () => this.visits.set([]),
    });
  }

  private fromAnc(a: MyAncVisit): Visit {
    const status = a.status === 'COMPLETED' ? 'done' : a.status === 'MISSED' ? 'missed' : a.status === 'CANCELLED' ? 'cancelled' : 'booked';
    return { id: a.id, title: `Check-up ${a.visitNumber} during pregnancy`, when: a.performedAt ?? a.scheduledDate, status };
  }

  private fromPostpartum(p: MyPostpartumVisit): Visit {
    const status = p.status === 'COMPLETED' ? 'done' : p.status === 'OVERDUE' ? 'late' : p.status === 'MISSED' ? 'missed' : 'booked';
    return { id: p.id, title: `After-birth check-up (${human(p.type)})`, when: p.completedAt ?? p.dueAt, status };
  }

  protected state(v: Visit) { return STATE_WORDS[v.status]; }
  protected episodeWords(e: MyEpisode): string { return EPISODE_WORDS[e.status] ?? 'Your care is in progress.'; }
  protected weeks(e: MyEpisode): string {
    const w = Math.floor(e.gestationalDays / 7);
    const d = e.gestationalDays % 7;
    return d === 0 ? `${w} weeks` : `${w} weeks, ${d} ${d === 1 ? 'day' : 'days'}`;
  }
  protected vaccine(i: MyImmunization): string { return i.vaccine?.display || i.vaccine?.code || 'Vaccine'; }
  protected imm(i: MyImmunization): { label: string; icon: string; cls: string } {
    if (i.status === 'COMPLETED') return { label: 'Done', icon: 'ph-check-circle', cls: 'text-risk-routine' };
    if (i.status === 'MISSED' || i.overdue) return { label: 'Overdue', icon: 'ph-warning', cls: 'text-risk-urgent' };
    if (i.status === 'NOT_DONE') return { label: 'Not given', icon: 'ph-x-circle', cls: 'text-muted-foreground' };
    return { label: 'Due', icon: 'ph-clock', cls: 'text-primary' };
  }
}
