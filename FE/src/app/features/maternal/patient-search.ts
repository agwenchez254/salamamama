import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { LiveAnnouncer } from '@angular/cdk/a11y';
import { MaternalApi, PatientListItem } from './maternal.api';

@Component({
  selector: 'ul-patient-search',
  imports: [FormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-4">{{ target() === 'billing' ? 'Billing · find a patient' : 'SalamaMama · find a mother' }}</h1>
    <form class="flex gap-2 mb-4" role="search" (ngSubmit)="search()">
      <label for="q" class="sr-only">Name or MRN (at least 2 characters)</label>
      <input id="q" name="q" [(ngModel)]="q" minlength="2" placeholder="Name or MRN" class="rounded-md border border-border px-3 py-2 w-72" />
      <button type="submit" class="rounded-md bg-primary px-4 py-2 text-primary-foreground">Search</button>
    </form>
    @if (error(); as e) { <p role="alert" class="text-risk-emergent">{{ e }}</p> }
    @if (searched()) {
      <ul class="divide-y divide-border rounded-lg border border-border bg-card">
        @for (p of results(); track p.id) {
          <li class="p-3 flex justify-between items-center">
            <span>{{ p.givenName }} {{ p.familyName }} <span class="text-muted-foreground">· {{ p.mrn }} · born {{ p.birthDate }}</span></span>
            <a [routerLink]="['/', target(), 'patients', p.id]" class="underline">Open</a>
          </li>
        } @empty { <li class="p-6 text-center text-muted-foreground">No matching patients.</li> }
      </ul>
    }
  `,
})
export class PatientSearchPage {
  private readonly api = inject(MaternalApi);
  private readonly announcer = inject(LiveAnnouncer);
  /** Route data decides where "Open" leads: 'maternal' (default) or 'billing'. */
  readonly target = input<'maternal' | 'billing'>('maternal');
  q = '';
  readonly results = signal<PatientListItem[]>([]);
  readonly searched = signal(false);
  readonly error = signal<string | null>(null);

  search(): void {
    if (this.q.trim().length < 2) { this.error.set('Type at least 2 characters.'); return; }
    this.error.set(null);
    this.api.searchPatients(this.q.trim()).subscribe({
      next: (r) => { this.results.set(r.items); this.searched.set(true); void this.announcer.announce(`${r.items.length} patients found`); },
      error: (e) => this.error.set(e.status === 403 ? 'Your role cannot search patients.' : 'Search failed.'),
    });
  }
}
