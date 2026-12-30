import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Escalation, MaternalApi } from './maternal.api';
import { sev } from './severity';

/** Escalations are clinical safety signals: the server sorts EMERGENT first; every state change is explicit and audited server-side. */
@Component({
  selector: 'ul-escalation-queue',
  imports: [FormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-1">Escalations</h1>
    <p class="text-sm text-muted-foreground mb-4">Decision support only. A clinician decides what to do with each alert.</p>
    @if (error(); as e) { <p role="alert" class="text-risk-emergent mb-2">{{ e }}</p> }

    <ul class="space-y-3">
      @for (e of rows(); track e.id) {
        <li class="rounded-lg border border-border bg-card p-4">
          <div class="flex flex-wrap justify-between gap-2">
            <p class="font-medium" [class]="sev(e.severity).cls"><i class="ph-fill align-[-2px]" [class]="sev(e.severity).icon" aria-hidden="true"></i> {{ sev(e.severity).label }}</p>
            <p class="text-sm text-muted-foreground">{{ e.status }} · raised {{ e.raisedAt | date: 'medium' }}</p>
          </div>
          <p class="mt-1">{{ e.reason }}</p>
          <div class="mt-3 flex flex-wrap items-center gap-2">
            @if (e.status === 'OPEN') { <button type="button" class="rounded-md border border-border px-3 py-1" (click)="act(e, 'acknowledge')">Acknowledge</button> }
            @if (e.status === 'ACKNOWLEDGED') { <button type="button" class="rounded-md border border-border px-3 py-1" (click)="act(e, 'start')">Start</button> }
            @if (e.status !== 'RESOLVED') {
              <label [for]="'n' + e.id" class="sr-only">Resolution note</label>
              <input [id]="'n' + e.id" class="rounded-md border border-border px-2 py-1 grow min-w-48" placeholder="Resolution note" [ngModel]="notes()[e.id] || ''" (ngModelChange)="setNote(e.id, $event)" />
              <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground" (click)="act(e, 'resolve')">Resolve</button>
            }
          </div>
        </li>
      } @empty { <li class="p-6 text-center text-muted-foreground">No active escalations.</li> }
    </ul>
  `,
})
export class EscalationQueuePage implements OnInit {
  private readonly api = inject(MaternalApi);
  private readonly announcer = inject(LiveAnnouncer);
  protected readonly sev = sev;
  readonly rows = signal<Escalation[]>([]);
  readonly notes = signal<Record<string, string>>({});
  readonly error = signal<string | null>(null);

  ngOnInit(): void { this.load(); }
  setNote(id: string, v: string): void { this.notes.update((n) => ({ ...n, [id]: v })); }

  load(): void {
    this.api.escalations(['OPEN', 'ACKNOWLEDGED', 'IN_PROGRESS'], 'severity,asc', 0).subscribe({
      next: (r) => { this.rows.set(r.items); this.error.set(null); },
      error: () => this.error.set('Could not load escalations.'),
    });
  }

  act(e: Escalation, action: 'acknowledge' | 'start' | 'resolve'): void {
    this.api.escalationAction(e.id, action, this.notes()[e.id]).subscribe({
      next: () => { void this.announcer.announce(`Escalation ${action}d`); this.load(); },
      error: (err) => {
        this.error.set(err.status === 409 ? 'Someone else changed this escalation. Reloaded.' : 'Action failed.');
        this.load();
      },
    });
  }
}
