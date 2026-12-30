import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { LiveAnnouncer } from '@angular/cdk/a11y';
import { Subject, map } from 'rxjs';
import { debouncedSearch } from '../../core/debounced-search';
import { MaternalApi, PatientListItem } from './maternal.api';

@Component({
  selector: 'ul-patient-search',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-4">{{ target() === 'billing' ? 'Billing · find a patient' : 'SalamaMama · find a mother' }}</h1>
    <div class="mb-4" role="search">
      <label for="q" class="sr-only">Name or MRN (at least 2 characters). Results appear as you type.</label>
      <input id="q" name="q" type="search" [ngModel]="q()" (ngModelChange)="type($event)" placeholder="Name or MRN" autocomplete="off" class="rounded-md border border-border px-3 py-2 w-72" />
    </div>
    @if (error(); as e) { <p role="alert" class="text-risk-emergent">{{ e }}</p> }
    @if (loading()) {
      <div class="space-y-2" aria-hidden="true"><div class="skeleton h-11 w-full"></div><div class="skeleton h-11 w-full"></div></div>
    } @else if (searched()) {
      <ul class="divide-y divide-border rounded-lg border border-border bg-card">
        @for (p of results(); track p.id) {
          <li class="clickable p-3 flex justify-between items-center gap-3" tabindex="0" role="link" [attr.aria-label]="'Open ' + p.givenName + ' ' + p.familyName"
              (click)="open(p.id)" (keydown.enter)="open(p.id)">
            <span>{{ p.givenName }} {{ p.familyName }} <span class="text-muted-foreground">· {{ p.mrn }} · born {{ p.birthDate }}</span></span>
            <i class="ph ph-arrow-right text-muted-foreground" aria-hidden="true"></i>
          </li>
        } @empty { <li class="p-6 text-center text-muted-foreground">No patients match "{{ lastQuery() }}".</li> }
      </ul>
    }
  `,
})
export class PatientSearchPage {
  private readonly api = inject(MaternalApi);
  private readonly announcer = inject(LiveAnnouncer);
  /** Route data decides where a chosen row leads: 'maternal' (default) or 'billing'. */
  readonly target = input<'maternal' | 'billing'>('maternal');
  private readonly router = inject(Router);
  private readonly typed$ = new Subject<string>();
  readonly q = signal('');
  readonly loading = signal(false);
  readonly lastQuery = signal('');
  readonly results = signal<PatientListItem[]>([]);
  readonly searched = signal(false);
  readonly error = signal<string | null>(null);

  constructor() {
    debouncedSearch(this.typed$, (term) => this.api.searchPatients(term).pipe(map((r) => r.items)))
      .pipe(takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((st) => {
        switch (st.status) {
          case 'idle': this.error.set(null); this.loading.set(false); this.searched.set(false); this.results.set([]); break;
          case 'short': this.error.set('Type at least 2 characters.'); this.loading.set(false); break;
          case 'loading': this.error.set(null); this.loading.set(true); break;
          case 'done':
            this.results.set(st.items); this.lastQuery.set(st.term); this.searched.set(true); this.loading.set(false);
            void this.announcer.announce(`${st.items.length} patients found`);
            break;
          case 'error':
            this.loading.set(false);
            this.error.set((st.error as { status?: number })?.status === 403 ? 'Your role cannot search patients.' : 'Search failed.');
            break;
        }
      });
  }

  type(v: string): void { this.q.set(v); this.typed$.next(v); }

  protected open(id: string, e?: Event): void {
    if (e && (e.target as HTMLElement).closest('button, a, input, select, textarea')) return;
    void this.router.navigate(['/', this.target(), 'patients', id]);
  }
}
