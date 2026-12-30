import { ChangeDetectionStrategy, Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { ModeService, Mode } from '../core/mode';
import { ACCENTS, accentSwatch, applyTheme, DEFAULT_THEME, loadTheme, saveTheme, SIDEBARS, SidebarId, sidebarSwatch, ThemeChoice } from '../core/themes';

/** Tab on the right edge that opens the theme picker. Changes apply live and are remembered on this device. */
@Component({
  selector: 'ul-theme-customizer',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button type="button" class="bare fixed right-0 top-1/2 z-20 grid h-11 w-10 -translate-y-1/2 place-items-center rounded-l-lg border border-r-0 border-border bg-primary text-primary-foreground shadow-md transition-[width] hover:w-12"
            aria-label="Customise theme" title="Customise theme" aria-haspopup="dialog" (click)="open()">
      <i class="ph ph-palette text-xl" aria-hidden="true"></i>
    </button>

    <dialog #dlg class="m-auto w-[min(32rem,calc(100%-2rem))] max-h-[90dvh] overflow-y-auto rounded-xl border border-border bg-card p-0 text-foreground shadow-xl backdrop:bg-black/40"
            aria-labelledby="theme-title" (click)="backdrop($event)">
      <div class="space-y-6 p-6">
        <div class="flex items-start justify-between gap-4">
          <div>
            <h2 id="theme-title" class="text-lg font-semibold">Customise theme</h2>
            <p class="mt-1 text-sm text-muted-foreground">Pick an accent and a sidebar colour. Changes apply straight away and are kept on this device.</p>
          </div>
          <button type="button" class="bare grid size-8 shrink-0 place-items-center rounded-md text-muted-foreground hover:bg-muted hover:text-foreground" aria-label="Close" (click)="close()"><i class="ph ph-x" aria-hidden="true"></i></button>
        </div>

        <section aria-labelledby="acc-h">
          <h3 id="acc-h" class="text-sm font-medium">Accent colour</h3>
          <p class="mb-3 text-xs text-muted-foreground">Buttons, focus rings, links and the active menu item.</p>
          <div class="grid grid-cols-2 gap-2 sm:grid-cols-3">
            @for (a of accents; track a.id) {
              <button type="button" [attr.aria-pressed]="theme().accent === a.id" (click)="choose({ accent: a.id, sidebar: theme().sidebar })"
                      class="bare flex items-center gap-2 rounded-lg border bg-card p-2 text-left text-sm transition-colors hover:bg-muted"
                      [class.border-foreground]="theme().accent === a.id" [class.border-border]="theme().accent !== a.id">
                <span class="size-6 shrink-0 rounded-md" [style.background]="swatch(a)"></span>
                <span class="flex-1">{{ a.label }}</span>
                @if (theme().accent === a.id) { <i class="ph ph-check" aria-hidden="true"></i> }
              </button>
            }
          </div>
        </section>

        <section aria-labelledby="sb-h">
          <h3 id="sb-h" class="text-sm font-medium">Sidebar colour</h3>
          <p class="mb-3 text-xs text-muted-foreground">{{ currentAccentLabel() }} pairs best with {{ pairLabel() }}.</p>
          <div class="grid grid-cols-2 gap-2 sm:grid-cols-3">
            @for (s of sidebars; track s.id) {
              <button type="button" [attr.aria-pressed]="theme().sidebar === s.id" (click)="choose({ accent: theme().accent, sidebar: s.id })"
                      class="bare space-y-2 rounded-lg border bg-card p-2 text-left text-sm transition-colors hover:bg-muted"
                      [class.border-foreground]="theme().sidebar === s.id" [class.border-border]="theme().sidebar !== s.id">
                <span class="flex h-9 items-center rounded-md border border-border px-2" [style.background]="sbSwatch(s)"><span class="h-2.5 w-full rounded-sm bg-primary/70"></span></span>
                <span class="flex items-center justify-between gap-1">
                  <span>{{ s.label }}</span>
                  @if (theme().sidebar === s.id) { <i class="ph ph-check" aria-hidden="true"></i> }
                  @else if (s.id === pairId()) { <span class="text-xs text-muted-foreground">Pairs</span> }
                </span>
              </button>
            }
          </div>
          @if (!matched()) {
            <button type="button" class="mt-3" (click)="choose({ accent: theme().accent, sidebar: pairId() })">Use matching sidebar</button>
          }
        </section>

        <section aria-labelledby="mode-h">
          <h3 id="mode-h" class="mb-3 text-sm font-medium">Mode</h3>
          <div class="grid grid-cols-3 gap-2">
            @for (m of modes; track m.id) {
              <button type="button" [attr.aria-pressed]="mode.mode() === m.id" (click)="mode.set(m.id)"
                      class="bare flex items-center justify-center gap-2 rounded-lg border bg-card p-2 text-sm transition-colors hover:bg-muted"
                      [class.border-foreground]="mode.mode() === m.id" [class.border-border]="mode.mode() !== m.id">
                <i class="ph" [class]="m.icon" aria-hidden="true"></i>{{ m.label }}
              </button>
            }
          </div>
        </section>

        <div class="flex justify-end">
          <button type="button" class="bare rounded-md px-3 py-1.5 text-sm text-muted-foreground hover:bg-muted hover:text-foreground" (click)="choose(defaults)">Reset to default</button>
        </div>
      </div>
    </dialog>
  `,
})
export class ThemeCustomizer {
  protected readonly accents = ACCENTS;
  protected readonly sidebars = SIDEBARS;
  protected readonly defaults = DEFAULT_THEME;
  protected readonly mode = inject(ModeService);
  protected readonly modes: { id: Mode; label: string; icon: string }[] = [
    { id: 'light', label: 'Light', icon: 'ph-sun' },
    { id: 'dark', label: 'Dark', icon: 'ph-moon' },
    { id: 'system', label: 'System', icon: 'ph-desktop' },
  ];
  protected readonly theme = signal<ThemeChoice>(loadTheme());
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');

  protected swatch = accentSwatch;
  protected sbSwatch = sidebarSwatch;

  protected pairId(): SidebarId { return (ACCENTS.find((a) => a.id === this.theme().accent) ?? ACCENTS[0]).pair; }
  protected pairLabel(): string { return SIDEBARS.find((s) => s.id === this.pairId())?.label ?? ''; }
  protected currentAccentLabel(): string { return (ACCENTS.find((a) => a.id === this.theme().accent) ?? ACCENTS[0]).label; }
  protected matched(): boolean { return this.pairId() === this.theme().sidebar; }

  protected choose(next: ThemeChoice): void { this.theme.set(next); applyTheme(next); saveTheme(next); }
  protected open(): void { this.dlg().nativeElement.showModal(); }
  protected close(): void { this.dlg().nativeElement.close(); }
  /** A click on the dim area outside the panel closes it. */
  protected backdrop(e: MouseEvent): void { if (e.target === this.dlg().nativeElement) this.close(); }
}
