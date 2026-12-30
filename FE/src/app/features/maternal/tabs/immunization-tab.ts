import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { catchError, forkJoin, Observable, of } from 'rxjs';
import { problemText } from '../../patients/patients.api';
import { Immunization, MaternalApi } from '../maternal.api';

interface Group { key: string; title: string; patientId: string; items: Immunization[]; }

const STATUS: Record<string, { label: string; icon: string; cls: string }> = {
  DUE: { label: 'Due', icon: 'ph-syringe', cls: 'text-risk-elevated' },
  COMPLETED: { label: 'Given', icon: 'ph-check-circle', cls: 'text-risk-routine' },
  MISSED: { label: 'Missed', icon: 'ph-warning', cls: 'text-risk-urgent' },
  NOT_DONE: { label: 'Not given', icon: 'ph-x-circle', cls: 'text-muted-foreground' },
};

/** The mother's own vaccines, plus the starter schedule created for each live newborn when the delivery was recorded. */
@Component({
  selector: 'ul-immunization-tab',
  imports: [FormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (message(); as m) { <p role="status" class="mb-2 text-sm text-risk-routine">{{ m }}</p> }
    @if (error(); as e) { <p role="alert" class="mb-2 text-sm text-risk-emergent">{{ e }}</p> }
    @if (!loaded()) { <div class="space-y-2" aria-hidden="true"><div class="skeleton h-10 w-full"></div><div class="skeleton h-10 w-full"></div></div> }
    @for (g of groups(); track g.key) {
      <section class="surface mb-5 p-5" [attr.aria-label]="g.title">
        <h2 class="mb-3 text-sm font-medium">{{ g.title }}</h2>
        @if (!g.items.length) { <p class="text-sm text-muted-foreground">No vaccines scheduled.</p> }
        <ul class="divide-y divide-border text-sm">
          @for (i of g.items; track i.id) {
            <li class="flex flex-wrap items-center gap-x-4 gap-y-2 py-2.5">
              <span class="grow"><span class="font-medium">{{ i.vaccine?.display ?? i.vaccine?.code ?? 'Vaccine' }}</span> <span class="text-muted-foreground">dose {{ i.doseNumber }}</span>
                <span class="block text-xs text-muted-foreground">@if (i.status === 'COMPLETED' && i.administeredAt) { given {{ i.administeredAt | date: 'mediumDate' }} } @else { due {{ i.dueDate | date: 'mediumDate' }} }</span></span>
              <span class="inline-flex items-center gap-1.5 whitespace-nowrap" [class]="i.overdue && i.status !== 'COMPLETED' ? 'text-risk-urgent' : st(i.status).cls">
                <i class="ph-fill" [class]="i.overdue && i.status !== 'COMPLETED' ? 'ph-warning' : st(i.status).icon" aria-hidden="true"></i>{{ i.overdue && i.status !== 'COMPLETED' ? 'Overdue' : st(i.status).label }}</span>
              @if (i.status === 'DUE' || i.status === 'MISSED') {
                @if (giving() === i.id) {
                  <form class="flex items-end gap-2" (ngSubmit)="give(i)">
                    <div class="grid gap-1"><label [for]="'lot-' + i.id" class="text-xs font-medium">Lot number (optional)</label>
                      <input [id]="'lot-' + i.id" name="lot" maxlength="40" [(ngModel)]="lot" class="w-36" /></div>
                    <button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">Confirm given</button>
                    <button type="button" class="bare text-sm underline" (click)="giving.set(null)">Cancel</button>
                  </form>
                } @else {
                  <button type="button" (click)="startGive(i)" [attr.aria-label]="'Record ' + (i.vaccine?.display ?? 'vaccine') + ' dose ' + i.doseNumber + ' as given'">Record as given</button>
                }
              }
            </li>
          }
        </ul>
      </section>
    }
  `,
})
export class ImmunizationTab implements OnInit {
  private readonly api = inject(MaternalApi);
  private readonly announcer = inject(LiveAnnouncer);
  readonly patientId = input.required<string>();
  readonly episodeId = input.required<string>();

  readonly groups = signal<Group[]>([]);
  readonly loaded = signal(false);
  readonly giving = signal<string | null>(null);
  readonly busy = signal(false);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  lot = '';

  protected st = (s: string) => STATUS[s] ?? STATUS['NOT_DONE'];

  ngOnInit(): void { this.load(); }

  load(): void {
    // Newborns are separate patients, so find them through the delivery; no delivery means no babies yet.
    this.api.delivery(this.episodeId()).pipe(catchError(() => of(null))).subscribe((d) => {
      const babies = (d?.newborns ?? []).filter((n) => n.patientId);
      const calls: Record<string, Observable<Immunization[]>> = { mother: this.api.immunizations(this.patientId()).pipe(catchError(() => of([]))) };
      babies.forEach((n, idx) => { calls[`b${idx}`] = this.api.immunizations(n.patientId as string).pipe(catchError(() => of([]))); });
      forkJoin(calls).subscribe((res) => {
        const sort = (l: Immunization[]) => [...l].sort((a, b) => a.dueDate.localeCompare(b.dueDate));
        const out: Group[] = [{ key: 'mother', title: 'Mother', patientId: this.patientId(), items: sort(res['mother'] ?? []) }];
        babies.forEach((n, idx) => out.push({ key: `b${idx}`, title: babies.length > 1 ? `Baby ${idx + 1}` : 'Baby', patientId: n.patientId as string, items: sort(res[`b${idx}`] ?? []) }));
        this.groups.set(out);
        this.loaded.set(true);
      });
    });
  }

  startGive(i: Immunization): void { this.lot = ''; this.giving.set(i.id); this.message.set(null); this.error.set(null); }

  give(i: Immunization): void {
    this.busy.set(true);
    this.api.administer(i.id, this.lot.trim() || null).subscribe({
      next: () => { this.busy.set(false); this.giving.set(null); this.message.set('Vaccine recorded as given.'); void this.announcer.announce('Vaccine recorded as given'); this.load(); },
      error: (e) => { this.busy.set(false); this.error.set(problemText(e, 'Could not record the vaccine.')); this.load(); },
    });
  }
}
