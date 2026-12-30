import { computed, effect, Injectable, signal } from '@angular/core';

export type Mode = 'light' | 'dark' | 'system';

const KEY = 'ul-mode';

/**
 * Light / dark mode. "system" follows the operating system and updates live when it changes.
 * The choice is remembered on this device. index.html applies the class before first paint, so there is no flash.
 */
@Injectable({ providedIn: 'root' })
export class ModeService {
  readonly mode = signal<Mode>(this.load());
  private readonly systemDark = signal(matchMedia('(prefers-color-scheme: dark)').matches);
  /** What is actually showing right now. */
  readonly dark = computed(() => this.mode() === 'dark' || (this.mode() === 'system' && this.systemDark()));

  constructor() {
    matchMedia('(prefers-color-scheme: dark)').addEventListener('change', (e) => this.systemDark.set(e.matches));
    effect(() => document.documentElement.classList.toggle('dark', this.dark()));
  }

  set(mode: Mode): void {
    this.mode.set(mode);
    try { localStorage.setItem(KEY, mode); } catch { /* storage unavailable: the mode still applies for this visit */ }
  }

  /** Quick switch between the two visible states. */
  toggle(): void { this.set(this.dark() ? 'light' : 'dark'); }

  private load(): Mode {
    try {
      const v = localStorage.getItem(KEY);
      return v === 'light' || v === 'dark' || v === 'system' ? v : 'system';
    } catch { return 'system'; }
  }
}
