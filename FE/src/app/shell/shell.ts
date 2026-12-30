import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthStore } from '../core/auth.store';
import { EntitlementsStore } from '../core/entitlements.store';
import { NAV } from './nav';

@Component({
  selector: 'ul-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a href="#main" class="sr-only focus:not-sr-only focus:absolute focus:left-3 focus:top-3 rounded-md bg-card px-3 py-2 border border-border">Skip to content</a>

    <div class="min-h-[100dvh] lg:grid lg:grid-cols-[16rem_1fr]">
      <!-- mobile top bar -->
      <div class="lg:hidden sticky top-0 z-30 flex items-center justify-between border-b border-border bg-background/85 backdrop-blur px-4 h-14">
        <a routerLink="/" class="flex items-center gap-2 font-semibold tracking-tight"><span class="grid size-7 place-items-center rounded-lg bg-primary text-primary-foreground"><i class="ph ph-heartbeat"></i></span>UzimaLedger</a>
        <button type="button" class="bare grid size-9 place-items-center rounded-md border border-border bg-card" (click)="open.set(!open())" [attr.aria-expanded]="open()" aria-controls="sidebar" aria-label="Menu"><i class="ph" [class.ph-list]="!open()" [class.ph-x]="open()"></i></button>
      </div>

      <aside id="sidebar" [class]="'border-r border-border bg-sidebar flex-col lg:sticky lg:top-0 lg:h-[100dvh] lg:flex ' + (open() ? 'flex fixed inset-x-0 top-14 bottom-0 z-30' : 'hidden')">
        <a routerLink="/" class="hidden lg:flex items-center gap-2.5 px-5 h-16 font-semibold tracking-tight text-[15px]">
          <span class="grid size-8 place-items-center rounded-lg bg-primary text-primary-foreground shadow-[inset_0_1px_0_oklch(1_0_0/.18)]"><i class="ph ph-heartbeat text-lg"></i></span>UzimaLedger
        </a>
        <nav aria-label="Main" class="flex-1 overflow-y-auto px-3 py-2 lg:py-0 w-full">
          <p class="eyebrow px-3 pb-2 pt-3">Workspace</p>
          <ul class="space-y-0.5">
            @for (item of items(); track item.path) {
              <li>
                <a [routerLink]="item.path" routerLinkActive="bg-card !text-foreground shadow-[0_1px_2px_hsl(240_6%_10%/.06)] ring-1 ring-border" [routerLinkActiveOptions]="{ exact: item.path === '/maternal' }" ariaCurrentWhenActive="page"
                   class="flex items-center gap-3 rounded-lg px-3 py-2 text-sm text-muted-foreground transition-colors hover:text-foreground hover:bg-muted">
                  <i class="ph text-[18px]" [class]="item.icon"></i><span>{{ item.label }}</span>
                </a>
              </li>
            }
          </ul>
        </nav>
        <div class="border-t border-border p-3">
          <div class="flex items-center gap-3 rounded-lg p-2">
            <span class="grid size-9 shrink-0 place-items-center rounded-full bg-accent text-primary text-sm font-semibold ring-1 ring-border" aria-hidden="true">{{ initials() }}</span>
            <div class="min-w-0 grow">
              <p class="truncate text-sm font-medium leading-tight">{{ auth.user()?.fullName }}</p>
              <p class="truncate text-xs text-muted-foreground">{{ role() }}</p>
            </div>
            <button type="button" (click)="signOut()" class="bare grid size-8 place-items-center rounded-md text-muted-foreground hover:bg-muted hover:text-foreground" aria-label="Sign out" title="Sign out"><i class="ph ph-sign-out text-lg"></i></button>
          </div>
        </div>
      </aside>

      <main id="main" tabindex="-1" class="min-w-0 px-4 py-6 md:px-8 md:py-8 lg:px-10"><div class="mx-auto max-w-6xl"><router-outlet /></div></main>
    </div>
  `,
})
export class Shell implements OnInit {
  protected readonly auth = inject(AuthStore);
  private readonly ent = inject(EntitlementsStore);
  private readonly router = inject(Router);
  protected readonly open = signal(false);

  /** Only modules the facility has bought AND the user's role may use. The server re-checks both. */
  protected readonly items = computed(() => NAV.filter((n) => (!n.feature || this.ent.has(n.feature)) && (!n.roles || this.auth.hasAnyRole(...n.roles))));
  protected readonly initials = computed(() => (this.auth.user()?.fullName ?? '?').split(/\s+/).slice(0, 2).map((p) => p[0]).join('').toUpperCase());
  protected readonly role = computed(() => (this.auth.user()?.roles[0] ?? '').replace(/_/g, ' ').toLowerCase());

  ngOnInit(): void {
    void this.ent.load();
    this.router.events.subscribe((e) => { if (e instanceof NavigationEnd) this.open.set(false); });
  }

  async signOut(): Promise<void> {
    await this.auth.logout();
    this.ent.reset();
    await this.router.navigate(['/login']);
  }
}
