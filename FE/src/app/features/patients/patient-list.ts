import { LiveAnnouncer } from '@angular/cdk/a11y';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subject, map } from 'rxjs';
import { debouncedSearch } from '../../core/debounced-search';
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

    <div class="mb-5 max-w-xl" role="search">
      <label for="q" class="sr-only">Name, MRN or national ID (at least 2 characters). Results appear as you type.</label>
      <div class="relative">
        <i class="ph ph-magnifying-glass pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" aria-hidden="true"></i>
        <input id="q" name="q" type="search" [ngModel]="q()" (ngModelChange)="type($event)" placeholder="Name, MRN or national ID" autocomplete="off" class="w-full !pl-9" />
      </div>
    </div>

    @if (error(); as e) { <p role="alert" class="mb-3 text-sm text-risk-emergent">{{ e }}</p> }

    @if (busy()) {
      <div class="surface divide-y divide-border" aria-hidden="true">
        @for (n of [1, 2, 3]; track n) { <div class="flex items-center gap-4 p-4"><span class="skeleton size-9 rounded-full"></span><span class="skeleton h-4 w-56"></span></div> }
      </div>
    } @else if (searched()) {
      <ul class="surface divide-y divide-border overflow-hidden">
        @for (p of results(); track p.id) {
          <li>
            <a [routerLink]="['/patients', p.id]" class="clickable group flex items-center gap-4 px-5 py-3.5 hover:bg-muted/60">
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
  private readonly typed$ = new Subject<string>();
  readonly q = signal('');
  readonly results = signal<PatientListItem[]>([]);
  readonly searched = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly lastQuery = signal('');

  constructor() {
    debouncedSearch(this.typed$, (term) => this.api.search(term).pipe(map((r) => r.items)))
      .pipe(takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((st) => {
        switch (st.status) {
          case 'idle': this.error.set(null); this.busy.set(false); this.searched.set(false); this.results.set([]); break;
          case 'short': this.error.set('Type at least 2 characters.'); this.busy.set(false); break;
          case 'loading': this.error.set(null); this.busy.set(true); break;
          case 'done':
            this.results.set(st.items); this.lastQuery.set(st.term); this.searched.set(true); this.busy.set(false);
            void this.announcer.announce(`${st.items.length} patients found`);
            break;
          case 'error': this.busy.set(false); this.error.set(problemText(st.error, 'Search failed.')); break;
        }
      });
  }

  type(v: string): void { this.q.set(v); this.typed$.next(v); }
}
