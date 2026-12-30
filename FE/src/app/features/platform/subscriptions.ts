import { HttpClient } from '@angular/common/http';
import { LiveAnnouncer } from '@angular/cdk/a11y';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { API_BASE } from '../../core/environment';
import { Feature } from '../../core/models';

interface Facility { id: string; code: string; name: string; active: Feature[]; }

const FEATURES: { id: Feature; label: string; blurb: string; switchable: boolean }[] = [
  { id: 'CORE_HMS', label: 'Core HMS', blurb: 'Patients, encounters, appointments, billing. Always on.', switchable: false },
  { id: 'MATERNAL_SALAMAMAMA', label: 'SalamaMama maternal care', blurb: 'Antenatal, delivery and postpartum care.', switchable: true },
  { id: 'ETIMS_SHA_CONNECTOR', label: 'eTIMS & SHA connector', blurb: 'KRA fiscalization and payer claims.', switchable: true },
  { id: 'HRMS_PAYROLL_ADDON', label: 'HR & Payroll add-on', blurb: 'Employees, payroll, payslips. Does not touch clinical or billing data.', switchable: true },
];

/** Platform console for the vendor's SUPER_ADMIN. A facility's own admin cannot reach this: the server returns 403. */
@Component({
  selector: 'ul-subscriptions',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-1">Subscriptions</h1>
    <p class="text-sm text-muted-foreground mb-4">Switching a module takes effect immediately for that facility's users. Data is kept when a module is suspended.</p>
    @if (message(); as m) { <p role="status" class="mb-2">{{ m }}</p> }
    @if (error(); as e) { <p role="alert" class="mb-2 text-risk-emergent">{{ e }}</p> }

    @for (f of facilities(); track f.id) {
      <section class="mb-6 rounded-lg border border-border bg-card p-4" [attr.aria-labelledby]="'h' + f.id">
        <h2 [id]="'h' + f.id" class="font-semibold">{{ f.name }} <span class="text-sm font-normal text-muted-foreground">({{ f.code }})</span></h2>
        <ul class="mt-2 divide-y divide-border">
          @for (ft of features; track ft.id) {
            <li class="py-3 flex flex-wrap items-center justify-between gap-2">
              <div>
                <p class="font-medium">{{ ft.label }}</p>
                <p class="text-sm text-muted-foreground">{{ ft.blurb }}</p>
              </div>
              <div class="flex items-center gap-2">
                <span [class]="isOn(f, ft.id) ? 'text-risk-routine' : 'text-muted-foreground'">
                  <i class="ph-fill align-[-2px]" [class]="isOn(f, ft.id) ? 'ph-check-circle' : 'ph-circle'" aria-hidden="true"></i> {{ isOn(f, ft.id) ? 'Active' : 'Not active' }}</span>
                @if (ft.switchable) {
                  @if (pending() === f.id + ft.id) {
                    <button type="button" class="rounded-md bg-primary px-3 py-1 text-primary-foreground" (click)="apply(f, ft.id, !isOn(f, ft.id))">Confirm {{ isOn(f, ft.id) ? 'suspend' : 'activate' }}</button>
                    <button type="button" class="rounded-md border border-border px-3 py-1" (click)="pending.set(null)">Cancel</button>
                  } @else {
                    <button type="button" class="rounded-md border border-border px-3 py-1" (click)="pending.set(f.id + ft.id)"
                            [attr.aria-label]="(isOn(f, ft.id) ? 'Suspend ' : 'Activate ') + ft.label + ' for ' + f.name">{{ isOn(f, ft.id) ? 'Suspend' : 'Activate' }}</button>
                  }
                }
              </div>
            </li>
          }
        </ul>
      </section>
    } @empty { <p class="text-muted-foreground">No facilities found.</p> }
  `,
})
export class SubscriptionsPage implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly announcer = inject(LiveAnnouncer);
  protected readonly features = FEATURES;
  readonly facilities = signal<Facility[]>([]);
  readonly pending = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);

  ngOnInit(): void { this.load(); }
  isOn(f: Facility, id: Feature): boolean { return f.active.includes(id); }

  load(): void {
    this.http.get<Facility[]>(`${API_BASE}/api/v1/entitlements/facilities`).subscribe({
      next: (r) => this.facilities.set(r),
      error: (e) => this.error.set(e.status === 403 ? 'Only a platform super admin can manage subscriptions.' : 'Could not load facilities.'),
    });
  }

  apply(f: Facility, feature: Feature, active: boolean): void {
    this.http.put(`${API_BASE}/api/v1/entitlements/facilities/${f.id}/${feature}`, { active }).subscribe({
      next: () => {
        this.pending.set(null);
        this.error.set(null);
        const m = `${FEATURES.find((x) => x.id === feature)?.label} ${active ? 'activated' : 'suspended'} for ${f.name}.`;
        this.message.set(m);
        void this.announcer.announce(m);
        this.load();
      },
      error: (e) => { this.pending.set(null); this.error.set(e.status === 403 ? 'Not allowed.' : 'Could not change the subscription.'); },
    });
  }
}
