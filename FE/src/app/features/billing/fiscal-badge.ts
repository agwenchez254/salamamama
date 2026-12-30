import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { FiscalStatus } from './billing.api';

const META: Record<FiscalStatus, { label: string; icon: string; cls: string; hint: string }> = {
  PENDING_FISCALIZATION: { label: 'Pending fiscalization', icon: 'ph-clock', cls: 'text-risk-elevated', hint: 'Queued to be sent to KRA eTIMS. Care and billing continue meanwhile.' },
  FAILED_RETRYABLE: { label: 'Retrying', icon: 'ph-arrow-clockwise', cls: 'text-risk-urgent', hint: 'The last attempt failed (for example an outage). It will be retried automatically.' },
  RECONCILIATION_REQUIRED: { label: 'Needs reconciliation', icon: 'ph-warning', cls: 'text-risk-emergent', hint: 'Automatic fiscalization stopped. A billing user must resolve it.' },
  FISCALIZED: { label: 'Fiscalized', icon: 'ph-check-circle', cls: 'text-risk-routine', hint: 'Accepted by KRA eTIMS.' },
  NOT_REQUIRED: { label: 'Not applicable', icon: 'ph-minus', cls: 'text-muted-foreground', hint: 'Fiscalization does not apply (draft, void, or eTIMS connector not active).' },
};

/** Status shown as icon + text (never colour alone) with the explanation available as a title and to screen readers. */
@Component({
  selector: 'ul-fiscal-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span class="font-medium" [class]="m().cls" [attr.title]="m().hint"><i class="ph-fill align-[-2px]" [class]="m().icon" aria-hidden="true"></i> {{ m().label }}<span class="sr-only">. {{ m().hint }}</span></span>`,
  styles: `.sr-only{position:absolute;width:1px;height:1px;overflow:hidden;clip:rect(0 0 0 0);white-space:nowrap}`,
})
export class FiscalBadge {
  readonly status = input.required<FiscalStatus>();
  protected readonly m = computed(() => META[this.status()] ?? META.NOT_REQUIRED);
}
