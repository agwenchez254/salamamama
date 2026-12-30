import { LiveAnnouncer } from '@angular/cdk/a11y';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { PatientListItem, PatientsApi, problemText } from './patients.api';

/** Front-desk entry point: find an existing patient first (avoids duplicate records), or register a new one. */
@Component({
  selector: 'ul-patient-list',
  imports: [FormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header class="mb-6 flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 class="text-2xl font-semibold">Patients</h1>
        <p class="mt-1 text-sm text-muted-foreground">Search by name, MRN or national ID before registering, so the same person is not entered twice.</p>
      </div>
      <a routerLink="/patients/new" class="btn bg-primary text-primary-foreground"><i class="ph ph-user-plus" aria-hidden="true"></i> Register patient</a>
    </header>

    <form class="mb-5 flex max-w-xl gap-2" role="search" (ngSubmit)="search()">
      <label for="q" class="sr-only">Name, MRN or national ID (at least 2 characters)</label>
      <div class="relative grow">
        <i class="ph ph-magnifying-glass pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" aria-hidden="true"></i>
        <input id="q" name="q" [(ngModel)]="q" placeholder="Name, MRN or national ID" autocomplete="off" class="w-full !pl-9" />
      </div>
      <button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">{{ busy() ? 'Searching...' : 'Search' }}</button>
    </form>

    @if (error(); as e) { <p role="alert" class="mb-3 text-sm text-risk-emergent">{{ e }}</p> }

    @if (busy()) {
      <div class="surface divide-y divide-border" aria-hidden="true">
        @for (n of [1, 2, 3]; track n) { <div class="flex items-center gap-4 p-4"><span class="skeleton size-9 rounded-full"></span><span class="skeleton h-4 w-56"></span></div> }
      </div>
    } @else if (searched()) {
      <ul class="surface divide-y divide-border overflow-hidden">
        @for (p of results(); track p.id) {
          <li>
            <a [routerLink]="['/patients', p.id]" class="group flex items-center gap-4 px-5 py-3.5 hover:bg-muted/60">
              <span class="grid size-9 shrink-0 place-items-center rounded-full bg-accent text-sm font-semibold text-primary ring-1 ring-border" aria-hidden="true">{{ p.givenName[0] }}{{ p.familyName[0] }}</span>
              <span class="min-w-0 grow">
                <span class="block font-medium leading-tight">{{ p.givenName }} {{ p.familyName }}</span>
                <span class="block text-sm text-muted-foreground"><span class="num">{{ p.mrn }}</span> · born {{ p.birthDate }} · {{ p.sex }}</span>
              </span>
              <i class="ph ph-arrow-right text-muted-foreground transition-transform group-hover:translate-x-0.5" aria-hidden="true"></i>
            </a>
          </li>
        } @empty {
          <li class="px-6 py-12 text-center">
            <span class="mx-auto mb-3 grid size-11 place-items-center rounded-full bg-muted text-muted-foreground"><i class="ph ph-user-circle-dashed text-xl" aria-hidden="true"></i></span>
            <p class="font-medium">No patient found for "{{ lastQuery() }}"</p>
            <p class="mx-auto mt-1 max-w-sm text-sm text-muted-foreground">Check the spelling, or register them as a new patient.</p>
            <a routerLink="/patients/new" class="btn mt-4">Register patient</a>
          </li>
        }
      </ul>
    } @else {
      <div class="rounded-xl border border-dashed border-border px-6 py-12 text-center text-sm text-muted-foreground">
        Search for a patient to open their record, record consent or check them in.
      </div>
    }
  `,
})
export class PatientListPage {
  private readonly api = inject(PatientsApi);
  private readonly announcer = inject(LiveAnnouncer);
  q = '';
  readonly results = signal<PatientListItem[]>([]);
  readonly searched = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly lastQuery = signal('');

  search(): void {
    const term = this.q.trim();
    if (term.length < 2) { this.error.set('Type at least 2 characters.'); return; }
    this.error.set(null);
    this.busy.set(true);
    this.api.search(term).subscribe({
      next: (r) => {
        this.results.set(r.items);
        this.lastQuery.set(term);
        this.searched.set(true);
        this.busy.set(false);
        void this.announcer.announce(`${r.items.length} patients found`);
      },
      error: (e) => { this.busy.set(false); this.error.set(problemText(e, 'Search failed.')); },
    });
  }
}
