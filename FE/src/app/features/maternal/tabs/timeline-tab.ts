import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { MaternalApi, TimelineItem } from '../maternal.api';
import { sev } from '../severity';

@Component({
  selector: 'ul-timeline-tab',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error()) { <p role="alert" class="text-risk-emergent">Could not load the timeline.</p> }
    <ol class="space-y-2">
      @for (i of items(); track $index) {
        <li class="rounded-lg border border-border bg-card p-3">
          <p class="text-xs text-muted-foreground">{{ i.at | date: 'medium' }} · {{ i.kind }}</p>
          <p class="font-medium">
            @if (i.severity) { <span [class]="sev(i.severity).cls"><i class="ph-fill align-[-2px]" [class]="sev(i.severity).icon" aria-hidden="true"></i> {{ sev(i.severity).label }}:</span> }
            {{ i.title }}
          </p>
          @if (i.detail) { <p class="text-sm">{{ i.detail }}</p> }
          @if (i.status) { <p class="text-xs text-muted-foreground">{{ i.status }}</p> }
        </li>
      } @empty { <li class="text-muted-foreground">Nothing recorded yet.</li> }
    </ol>
  `,
})
export class TimelineTab {
  private readonly api = inject(MaternalApi);
  readonly episodeId = input.required<string>();
  readonly refresh = input(0);   // changes whenever a sibling tab saved something
  protected readonly sev = sev;
  readonly items = signal<TimelineItem[]>([]);
  readonly error = signal(false);

  constructor() {
    effect(() => {
      this.refresh();
      this.api.timeline(this.episodeId()).subscribe({ next: (r) => { this.items.set(r); this.error.set(false); }, error: () => this.error.set(true) });
    });
  }
}
