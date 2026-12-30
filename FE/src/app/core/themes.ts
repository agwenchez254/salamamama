/**
 * Dashboard theming, modelled on the jabali dashboard. A theme is two independent choices:
 *  - an accent (buttons, focus rings, links, the active menu item)
 *  - a sidebar style (the navigation surface)
 * Each accent names a sidebar that suits it, so one click gives a matched pair.
 * Colours are written as CSS variables into one <style> tag, so every component keeps using tokens.
 * The accents are calm clinical hues (teal, blue, green, violet) plus a rose for maternal care and a neutral graphite.
 */

export type SidebarId = 'soft' | 'midnight' | 'teal' | 'forest' | 'plum' | 'graphite';

export interface Accent { id: string; label: string; hue: number; chroma: number; neutral?: boolean; pair: SidebarId; }
export interface SidebarStyle { id: SidebarId; label: string; hue: number; chroma: number; tone: 'dark' | 'light'; }

export const ACCENTS: Accent[] = [
  { id: 'teal', label: 'Teal', hue: 195, chroma: 0.095, pair: 'soft' },
  { id: 'ocean', label: 'Ocean', hue: 245, chroma: 0.12, pair: 'midnight' },
  { id: 'emerald', label: 'Emerald', hue: 165, chroma: 0.1, pair: 'forest' },
  { id: 'violet', label: 'Violet', hue: 292, chroma: 0.12, pair: 'graphite' },
  { id: 'rose', label: 'Rose', hue: 8, chroma: 0.14, pair: 'plum' },
  { id: 'graphite', label: 'Graphite', hue: 260, chroma: 0.012, neutral: true, pair: 'soft' },
];

export const SIDEBARS: SidebarStyle[] = [
  { id: 'soft', label: 'Soft', hue: 250, chroma: 0.008, tone: 'light' },
  { id: 'midnight', label: 'Midnight', hue: 255, chroma: 0.09, tone: 'dark' },
  { id: 'teal', label: 'Deep teal', hue: 200, chroma: 0.075, tone: 'dark' },
  { id: 'forest', label: 'Forest', hue: 160, chroma: 0.075, tone: 'dark' },
  { id: 'plum', label: 'Plum', hue: 330, chroma: 0.08, tone: 'dark' },
  { id: 'graphite', label: 'Graphite', hue: 260, chroma: 0.012, tone: 'dark' },
];

export interface ThemeChoice { accent: string; sidebar: SidebarId; }

export const DEFAULT_THEME: ThemeChoice = { accent: 'teal', sidebar: 'soft' };

const KEY = 'ul-dashboard-theme';
const TAG = 'ul-theme';

export function loadTheme(): ThemeChoice {
  try {
    const raw = JSON.parse(localStorage.getItem(KEY) ?? 'null') as Partial<ThemeChoice> | null;
    const accent = ACCENTS.find((a) => a.id === raw?.accent)?.id ?? DEFAULT_THEME.accent;
    const sidebar = SIDEBARS.find((s) => s.id === raw?.sidebar)?.id ?? DEFAULT_THEME.sidebar;
    return { accent, sidebar };
  } catch {
    return DEFAULT_THEME;
  }
}

export function saveTheme(t: ThemeChoice): void {
  try { localStorage.setItem(KEY, JSON.stringify(t)); } catch { /* storage unavailable: the theme still applies for this visit */ }
}

const o = (l: number, c: number, h: number): string => `oklch(${l} ${+c.toFixed(4)} ${h})`;

function accentCss(a: Accent, dark: boolean): string {
  const { hue: h, chroma: c } = a;
  return [
    `--ring: ${o(dark ? 0.72 : 0.55, Math.max(c, 0.02), h)};`,
    `--accent: ${dark ? o(0.3, a.neutral ? 0.006 : c * 0.35, h) : o(0.96, a.neutral ? 0.004 : c * 0.22, h)};`,
    `--primary: ${a.neutral ? (dark ? o(0.9, 0.008, h) : o(0.27, 0.01, h)) : o(dark ? 0.74 : 0.46, c, h)};`,
    `--primary-foreground: ${dark ? o(0.2, 0.03, h) : o(0.985, 0.005, h)};`,
    `--sidebar-active: ${o(dark ? 0.86 : 0.9, a.neutral ? 0.01 : c * (dark ? 0.75 : 0.55), h)};`,
    `--sidebar-active-foreground: ${o(dark ? 0.26 : 0.27, a.neutral ? 0.01 : c * 0.7, h)};`,
  ].join('\n  ');
}

function sidebarCss(s: SidebarStyle, dark: boolean): string {
  const { hue: h, chroma: c } = s;
  const light = s.tone === 'light';
  const t = dark
    ? (light
        ? { bg: o(0.2, 0.01, 260), fg: o(0.9, 0.01, 260), hover: o(0.27, 0.012, 260), hoverFg: o(0.98, 0.005, 260), border: 'oklch(1 0 0 / 10%)' }
        : { bg: o(0.255, c * 0.9, h), fg: o(0.9, Math.min(c, 0.02), h), hover: o(0.33, c, h), hoverFg: o(0.98, 0.01, h), border: 'oklch(1 0 0 / 10%)' })
    : light
    ? { bg: o(0.972, c, h), fg: o(0.3, 0.012, h), hover: o(0.94, c * 1.6, h), hoverFg: o(0.2, 0.012, h), border: o(0.915, c * 1.2, h) }
    : { bg: o(0.31, c, h), fg: o(0.93, Math.min(c, 0.02), h), hover: o(0.38, c * 1.05, h), hoverFg: o(0.985, 0.01, h), border: o(0.4, c * 0.85, h) };
  return [
    `--sidebar: ${t.bg};`,
    `--sidebar-foreground: ${t.fg};`,
    `--sidebar-accent: ${t.hover};`,
    `--sidebar-accent-foreground: ${t.hoverFg};`,
    `--sidebar-border: ${t.border};`,
  ].join('\n  ');
}

export function applyTheme(t: ThemeChoice): void {
  const a = ACCENTS.find((x) => x.id === t.accent) ?? ACCENTS[0];
  const s = SIDEBARS.find((x) => x.id === t.sidebar) ?? SIDEBARS[0];
  const css = `:root {\n  ${accentCss(a, false)}\n  ${sidebarCss(s, false)}\n}\n.dark {\n  ${accentCss(a, true)}\n  ${sidebarCss(s, true)}\n}\n`;
  let el = document.getElementById(TAG) as HTMLStyleElement | null;
  if (!el) { el = document.createElement('style'); el.id = TAG; document.head.appendChild(el); }
  el.textContent = css;
}

/** Swatch colours for the picker, independent of the current theme. */
export const accentSwatch = (a: Accent): string => o(0.55, Math.max(a.chroma, 0.02), a.hue);
export const sidebarSwatch = (s: SidebarStyle): string => (s.tone === 'light' ? o(0.972, 0.008, 250) : o(0.31, s.chroma, s.hue));
