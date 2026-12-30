import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { EpdsResult, MaternalApi } from '../maternal.api';
import { sev } from '../severity';

const ITEMS = 10;
const CHOICES = [0, 1, 2, 3];

/**
 * Edinburgh Postnatal Depression Scale entry.
 * TODO: the validated item wording and answer options are licensed/translated text and must be supplied by the facility
 * (English, Kiswahili) before clinical use; this screen records the 0-3 score printed beside each answer on the paper/approved form.
 * Item 10 (self-harm) is always highlighted: any score above 0 triggers an emergent escalation on the server.
 */
@Component({
  selector: 'ul-epds-tab',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <p class="text-sm text-muted-foreground mb-3">Enter the score (0–3) marked on each of the 10 items. The total and any alert are calculated by the server.</p>
    <form (ngSubmit)="submit()" class="space-y-2">
      @for (n of items; track n) {
        <fieldset class="rounded-lg border border-border bg-card p-3" [class.border-risk-emergent]="n === 10">
          <legend class="px-1 font-medium">Item {{ n }}@if (n === 10) { <span class="text-risk-emergent"> · thoughts of self-harm</span> }</legend>
          <div class="flex gap-4">
            @for (c of choices; track c) {
              <label class="flex items-center gap-1"><input type="radio" [name]="'i' + n" [value]="c" [checked]="answers()[n - 1] === c" (change)="set(n - 1, c)" /> {{ c }}</label>
            }
          </div>
        </fieldset>
      }
      @if (error(); as e) { <p role="alert" class="text-risk-emergent">{{ e }}</p> }
      <button type="submit" class="rounded-md bg-primary px-4 py-2 text-primary-foreground">Score and save</button>
    </form>

    @if (result(); as r) {
      <div role="alert" class="mt-4 rounded-lg border-2 border-current p-3" [class]="r.selfHarmFlag ? sev('EMERGENT').cls : r.riskLevel === 'LOW' ? sev('ROUTINE').cls : sev('URGENT').cls">
        <p class="font-semibold">Score {{ r.totalScore }} · risk {{ r.riskLevel }}</p>
        @if (r.selfHarmFlag) { <p>Item 10 was positive. An emergent escalation was raised: please assess the mother now and follow your self-harm protocol.</p> }
        @if (r.escalation) { <p>Escalation: {{ r.escalation.reason }}</p> }
        @if (r.referral) { <p>A {{ r.referral.type }} referral was created ({{ r.referral.status }}).</p> }
        <p class="text-sm">This score supports, but does not replace, clinical assessment.</p>
      </div>
    }
  `,
})
export class EpdsTab {
  private readonly api = inject(MaternalApi);
  readonly episodeId = input.required<string>();
  readonly changed = output<void>();
  protected readonly sev = sev;
  protected readonly items = Array.from({ length: ITEMS }, (_, i) => i + 1);
  protected readonly choices = CHOICES;
  readonly answers = signal<(number | null)[]>(Array(ITEMS).fill(null));
  readonly result = signal<EpdsResult | null>(null);
  readonly error = signal<string | null>(null);

  set(i: number, v: number): void { this.answers.update((a) => a.map((x, j) => (j === i ? v : x))); }

  submit(): void {
    const a = this.answers();
    if (a.some((x) => x === null)) { this.error.set('Answer all 10 items. Unanswered items are not scored as zero.'); return; }
    this.error.set(null);
    this.api.submitEpds(this.episodeId(), a as number[]).subscribe({
      next: (r) => { this.result.set(r); this.answers.set(Array(ITEMS).fill(null)); this.changed.emit(); },
      error: () => this.error.set('Could not save the screening.'),
    });
  }
}
