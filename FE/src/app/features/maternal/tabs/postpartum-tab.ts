import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, OnInit, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Delivery, MaternalApi, PostpartumVisit } from '../maternal.api';
import { DeliveryForm } from './delivery-form';

interface PpForm {
  systolic?: number | null; diastolic?: number | null; lochia?: string; woundStatus?: string;
  contraceptionCounselled?: boolean; notes?: string;
}

@Component({
  selector: 'ul-postpartum-tab',
  imports: [FormsModule, DatePipe, DeliveryForm],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!loaded()) { <p>Loading…</p> }
    @else if (!delivery()) {
      <p class="mb-4 text-muted-foreground">No delivery has been recorded for this episode yet.</p>
      <ul-delivery-form [episodeId]="episodeId()" (saved)="load(); changed.emit()" />
    } @else {
      @if (delivery(); as d) {
        <p class="mb-3">Delivered {{ d.deliveredAt | date: 'medium' }} · {{ d.mode }} · {{ d.outcome }} · {{ d.newborns.length }} newborn(s)@if (d.bloodLossMl !== null) { · blood loss {{ d.bloodLossMl }} ml }</p>
        @if (message(); as m) { <p role="status" class="mb-2">{{ m }}</p> }
        @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }
        <ul class="space-y-2">
          @for (v of d.postpartumVisits; track v.id) {
            <li class="rounded-lg border border-border bg-card p-3">
              <div class="flex flex-wrap justify-between gap-2">
                <p class="font-medium">{{ v.type }} · window {{ v.dueAt | date: 'mediumDate' }} – {{ v.windowEnd | date: 'mediumDate' }}</p>
                <p class="text-sm" [class.text-risk-urgent]="v.status === 'OVERDUE'">
                  @if (v.status === 'OVERDUE') { <i class="ph-fill ph-warning align-[-2px]" aria-hidden="true"></i> } {{ v.status }}@if (v.late) { · completed late }
                </p>
              </div>
              @if (v.status !== 'COMPLETED' && v.status !== 'CANCELLED') {
                @if (open() === v.id) {
                  <form class="mt-3 grid gap-3 sm:grid-cols-2" (ngSubmit)="save(v)">
                    <label class="grid gap-1 text-sm">Systolic<input type="number" name="s" min="40" max="300" [(ngModel)]="form.systolic" class="rounded-md border border-border px-2 py-1" /></label>
                    <label class="grid gap-1 text-sm">Diastolic<input type="number" name="d" min="20" max="200" [(ngModel)]="form.diastolic" class="rounded-md border border-border px-2 py-1" /></label>
                    <label class="grid gap-1 text-sm">Lochia
                      <select name="l" [(ngModel)]="form.lochia" class="rounded-md border border-border px-2 py-1">
                        <option value="NORMAL">Normal</option><option value="HEAVY">Heavy</option><option value="FOUL_SMELLING">Foul-smelling</option><option value="ABSENT">Absent</option>
                      </select></label>
                    <label class="grid gap-1 text-sm">Wound
                      <select name="w" [(ngModel)]="form.woundStatus" class="rounded-md border border-border px-2 py-1">
                        <option value="NOT_APPLICABLE">Not applicable</option><option value="HEALING">Healing</option><option value="INFECTED">Infected</option><option value="DEHISCED">Dehisced</option>
                      </select></label>
                    <label class="flex items-center gap-2 text-sm sm:col-span-2"><input type="checkbox" name="c" [(ngModel)]="form.contraceptionCounselled" /> Contraception counselling done</label>
                    <label class="grid gap-1 text-sm sm:col-span-2">Notes<textarea name="n" rows="2" maxlength="2000" [(ngModel)]="form.notes" class="rounded-md border border-border px-2 py-1"></textarea></label>
                    <div class="sm:col-span-2 flex gap-2">
                      <button type="submit" class="rounded-md bg-primary px-3 py-1 text-primary-foreground">Save visit</button>
                      <button type="button" class="rounded-md border border-border px-3 py-1" (click)="open.set(null)">Cancel</button>
                    </div>
                  </form>
                } @else { <button type="button" class="mt-2 rounded-md border border-border px-3 py-1" (click)="start(v)">Record visit</button> }
              }
            </li>
          }
        </ul>
      }
    }
  `,
})
export class PostpartumTab implements OnInit {
  private readonly api = inject(MaternalApi);
  readonly episodeId = input.required<string>();
  readonly changed = output<void>();
  readonly delivery = signal<Delivery | null>(null);
  readonly loaded = signal(false);
  readonly open = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  form: PpForm = {};

  ngOnInit(): void { this.load(); }

  load(): void {
    this.api.delivery(this.episodeId()).subscribe({
      next: (d) => { this.delivery.set(d); this.loaded.set(true); },
      error: () => { this.delivery.set(null); this.loaded.set(true); },   // 404 = no delivery yet
    });
  }

  start(v: PostpartumVisit): void { this.form = { lochia: 'NORMAL', woundStatus: 'NOT_APPLICABLE' }; this.open.set(v.id); this.message.set(null); }

  save(v: PostpartumVisit): void {
    const body = Object.fromEntries(Object.entries(this.form).filter(([, x]) => x !== null && x !== '' && x !== undefined));
    this.api.completePostpartum(v.id, body).subscribe({
      next: () => { this.open.set(null); this.error.set(null); this.message.set('Visit saved.'); this.load(); this.changed.emit(); },
      error: () => this.error.set('Could not save the visit. Check the values and try again.'),
    });
  }
}
