import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthStore } from '../core/auth.store';
import { EntitlementsStore } from '../core/entitlements.store';
import { FEATURES, NAV } from './nav';

/** Landing page for every role: shows only what this user and facility can open (avoids redirect loops for roles without a ward queue). */
@Component({
  selector: 'ul-home',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header class="rise mb-8">
      <p class="eyebrow mb-2">{{ today }}</p>
      <h1 class="text-2xl md:text-3xl font-semibold">{{ greeting }}, {{ firstName() }}</h1>
      <p class="mt-1.5 text-muted-foreground">{{ showPlan() ? 'Here is what you can work on today.' : 'Here is where you can see your care and book visits.' }}</p>
    </header>

    <div [class]="showPlan() ? 'grid items-start gap-6 lg:grid-cols-[1.7fr_1fr] lg:gap-8' : 'grid items-start gap-6'">
      <section aria-labelledby="ws" class="rise surface overflow-hidden" style="--i:1">
        <h2 id="ws" class="px-5 py-3.5 text-sm font-medium border-b border-border">Your workspace</h2>
        <ul class="divide-y divide-border">
          @for (i of items(); track i.path) {
            <li>
              <a [routerLink]="i.path" class="group flex items-center gap-4 px-5 py-4 transition-colors hover:bg-muted/60">
                <span class="grid size-10 shrink-0 place-items-center rounded-lg bg-accent text-primary ring-1 ring-border transition-transform group-hover:-translate-y-px"><i class="ph text-xl" [class]="i.icon"></i></span>
                <span class="min-w-0 grow">
                  <span class="block font-medium leading-tight">{{ i.label }}</span>
                  <span class="block text-sm text-muted-foreground truncate">{{ i.blurb }}</span>
                </span>
                <i class="ph ph-arrow-right text-muted-foreground transition-transform group-hover:translate-x-0.5"></i>
              </a>
            </li>
          } @empty {
            <li class="px-6 py-12 text-center">
              <span class="mx-auto mb-3 grid size-11 place-items-center rounded-full bg-muted text-muted-foreground"><i class="ph ph-lock-simple text-xl"></i></span>
              <p class="font-medium">Nothing here yet</p>
              <p class="mx-auto mt-1 max-w-xs text-sm text-muted-foreground">{{ showPlan() ? "Your role has no screens in this facility's plan. Ask an administrator to review your access." : 'Nothing is available on your account yet. Please ask your clinic for help.' }}</p>
            </li>
          }
        </ul>
      </section>

      @if (showPlan()) {
      <aside aria-labelledby="plan" class="rise" style="--i:2">
        <h2 id="plan" class="eyebrow mb-3">Facility plan</h2>
        <ul class="divide-y divide-border border-y border-border">
          @for (f of features; track f.id) {
            <li class="flex items-center gap-3 py-3">
              <i class="ph text-lg text-muted-foreground" [class]="f.icon"></i>
              <span class="grow text-sm">{{ f.label }}</span>
              @if (ent.has(f.id)) {
                <span class="inline-flex items-center gap-1.5 text-xs text-risk-routine"><span class="relative flex size-2"><span class="absolute inline-flex size-full animate-ping rounded-full bg-risk-routine opacity-40"></span><span class="relative inline-flex size-2 rounded-full bg-risk-routine"></span></span>Active</span>
              } @else {
                <span class="text-xs text-muted-foreground">Not included</span>
              }
            </li>
          }
        </ul>
        <p class="mt-3 text-xs text-muted-foreground">Add-ons are switched on by your platform administrator and apply immediately.</p>
      </aside>
      }
    </div>
  `,
})
export class HomePage {
  protected readonly auth = inject(AuthStore);
  protected readonly ent = inject(EntitlementsStore);
  protected readonly features = FEATURES;
  /** The facility plan is for hospital staff. Patients never see it. */
  protected readonly showPlan = computed(() => !this.auth.hasAnyRole('PATIENT_MOTHER'));
  protected readonly firstName = computed(() => (this.auth.user()?.fullName ?? '').split(/\s+/)[0]);
  protected readonly items = computed(() => NAV.filter((n) => (!n.feature || this.ent.has(n.feature)) && (!n.roles || this.auth.hasAnyRole(...n.roles))));
  protected readonly greeting = (() => { const h = new Date().getHours(); return h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening'; })();
  protected readonly today = new Date().toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'long' });
}
