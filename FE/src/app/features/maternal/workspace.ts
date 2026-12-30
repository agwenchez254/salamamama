import { ChangeDetectionStrategy, Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AncTab } from './tabs/anc-tab';
import { EpdsTab } from './tabs/epds-tab';
import { ImmunizationTab } from './tabs/immunization-tab';
import { PostpartumTab } from './tabs/postpartum-tab';
import { ReferralTab } from './tabs/referral-tab';
import { TimelineTab } from './tabs/timeline-tab';
import { VitalsTab } from './tabs/vitals-tab';
import { Episode, MaternalApi } from './maternal.api';
import { gestation } from './severity';

type Tab = 'timeline' | 'anc' | 'vitals' | 'epds' | 'postpartum' | 'immunizations' | 'referrals';
const TABS: { id: Tab; label: string }[] = [
  { id: 'timeline', label: 'Timeline' }, { id: 'anc', label: 'Antenatal visits' }, { id: 'vitals', label: 'Blood pressure' },
  { id: 'epds', label: 'Mood screening (EPDS)' }, { id: 'postpartum', label: 'Delivery & postpartum' },
  { id: 'immunizations', label: 'Immunizations' }, { id: 'referrals', label: 'Referrals' },
];

@Component({
  selector: 'ul-maternal-workspace',
  imports: [FormsModule, RouterLink, TimelineTab, AncTab, VitalsTab, EpdsTab, PostpartumTab, ImmunizationTab, ReferralTab],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/maternal" class="underline text-sm"><i class="ph ph-arrow-left align-[-2px]" aria-hidden="true"></i> Find another mother</a>
    @if (error(); as e) { <p role="alert" class="mt-2 text-risk-emergent">{{ e }}</p> }

    @if (episode(); as ep) {
      <header class="my-3">
        <h1 class="text-2xl font-semibold">Pregnancy episode</h1>
        <p class="text-sm">
          <strong>{{ gest(ep.gestationalDays) }}</strong> · EDD {{ ep.edd }} ({{ ep.eddMethod.toLowerCase() }}) · G{{ ep.gravida }} P{{ ep.parity }} · {{ ep.status }}
        </p>
        @if (ep.riskFlags.length) { <p class="text-sm text-risk-elevated"><i class="ph-fill ph-warning-diamond align-[-2px]" aria-hidden="true"></i> Risk factors: {{ ep.riskFlags.join(', ') }}</p> }
      </header>

      <div role="tablist" aria-label="Maternal care sections" class="flex flex-wrap gap-1 border-b border-border">
        @for (t of tabs; track t.id) {
          <button type="button" role="tab" [id]="'tab-' + t.id" [attr.aria-selected]="tab() === t.id" [attr.aria-controls]="'panel-' + t.id"
                  [tabindex]="tab() === t.id ? 0 : -1" (click)="tab.set(t.id)" (keydown)="onKey($event)"
                  class="px-3 py-2 -mb-px border-b-2" [class]="tab() === t.id ? 'border-primary font-medium' : 'border-transparent text-muted-foreground'">{{ t.label }}</button>
        }
      </div>
      <section role="tabpanel" [id]="'panel-' + tab()" [attr.aria-labelledby]="'tab-' + tab()" class="pt-4">
        @switch (tab()) {
          @case ('timeline') { <ul-timeline-tab [episodeId]="ep.id" [refresh]="version()" /> }
          @case ('anc') { <ul-anc-tab [episodeId]="ep.id" (changed)="bump()" /> }
          @case ('vitals') { <ul-vitals-tab [patientId]="patientId()" [episodeId]="ep.id" (changed)="bump()" /> }
          @case ('epds') { <ul-epds-tab [episodeId]="ep.id" (changed)="bump()" /> }
          @case ('postpartum') { <ul-postpartum-tab [episodeId]="ep.id" (changed)="bump()" /> }
          @case ('immunizations') { <ul-immunization-tab [patientId]="patientId()" [episodeId]="ep.id" /> }
          @case ('referrals') { <ul-referral-tab [patientId]="patientId()" [episodeId]="ep.id" /> }
        }
      </section>
    } @else if (loaded()) {
      <h1 class="text-2xl font-semibold my-3">No pregnancy episode yet</h1>
      <form class="grid gap-3 max-w-md" (ngSubmit)="open()">
        <label class="grid gap-1 text-sm">Last menstrual period (LMP)
          <input type="date" name="lmp" [(ngModel)]="lmp" class="rounded-md border border-border px-3 py-2" /></label>
        <div class="flex gap-3">
          <label class="grid gap-1 text-sm">Gravida<input type="number" min="1" max="20" name="g" [(ngModel)]="gravida" class="rounded-md border border-border px-3 py-2 w-24" /></label>
          <label class="grid gap-1 text-sm">Parity<input type="number" min="0" max="20" name="p" [(ngModel)]="parity" class="rounded-md border border-border px-3 py-2 w-24" /></label>
        </div>
        <p class="text-xs text-muted-foreground">EDD is calculated from LMP (Naegele). An ultrasound EDD can be added later.</p>
        <button type="submit" class="rounded-md bg-primary px-4 py-2 text-primary-foreground w-fit">Open episode</button>
      </form>
    }
  `,
})
export class MaternalWorkspacePage implements OnInit {
  private readonly api = inject(MaternalApi);
  readonly patientId = input.required<string>();   // bound from the route
  protected readonly tabs = TABS;
  protected readonly gest = gestation;

  readonly episode = signal<Episode | null>(null);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);
  readonly tab = signal<Tab>('timeline');
  readonly version = signal(0);
  protected readonly activeTab = computed(() => this.tab());
  lmp = '';
  gravida = 1;
  parity = 0;

  ngOnInit(): void { this.loadEpisode(); }
  bump(): void { this.version.update((v) => v + 1); this.loadEpisode(); }

  loadEpisode(): void {
    this.api.episodes(this.patientId()).subscribe({
      next: (eps) => { this.episode.set(eps.find((e) => e.status === 'ACTIVE') ?? eps[0] ?? null); this.loaded.set(true); },
      error: (e) => { this.loaded.set(true); this.error.set(e.status === 403 ? 'You do not have access to this patient’s maternal record.' : 'Could not load the record.'); },
    });
  }

  open(): void {
    if (!this.lmp) { this.error.set('Enter the LMP date.'); return; }
    this.api.openEpisode({ patientId: this.patientId(), lmp: this.lmp, gravida: this.gravida, parity: this.parity, riskFlags: [] }).subscribe({
      next: (e) => { this.episode.set(e); this.error.set(null); },
      error: (e) => this.error.set(e.status === 409 ? 'This patient already has an active pregnancy episode.' : 'Could not open the episode.'),
    });
  }

  /** Roving arrow-key navigation between tabs (WAI-ARIA tabs pattern). */
  onKey(ev: KeyboardEvent): void {
    const i = TABS.findIndex((t) => t.id === this.tab());
    const next = ev.key === 'ArrowRight' ? (i + 1) % TABS.length : ev.key === 'ArrowLeft' ? (i + TABS.length - 1) % TABS.length : -1;
    if (next < 0) return;
    ev.preventDefault();
    this.tab.set(TABS[next].id);
    queueMicrotask(() => document.getElementById('tab-' + TABS[next].id)?.focus());
  }
}
