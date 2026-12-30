import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE } from './environment';
import { Role, Tokens, UserView } from './models';

const REFRESH_KEY = 'ul.refresh';

/**
 * Access token lives in memory only. The refresh token is kept in sessionStorage so a reload keeps the session but closing the tab ends it.
 * (A BFF with httpOnly cookies is the stronger production option; this is the pragmatic default for a first slice.)
 */
@Injectable({ providedIn: 'root' })
export class AuthStore {
  private readonly http = inject(HttpClient);
  private readonly _user = signal<UserView | null>(null);
  private _access: string | null = null;
  private inflightRefresh: Promise<boolean> | null = null;

  readonly user = this._user.asReadonly();
  readonly isAuthenticated = computed(() => this._user() !== null);
  readonly roles = computed(() => new Set<Role>(this._user()?.roles ?? []));

  get accessToken(): string | null { return this._access; }
  hasAnyRole(...roles: Role[]): boolean { const mine = this.roles(); return roles.some((r) => mine.has(r)); }

  async login(username: string, password: string): Promise<void> {
    this.apply(await firstValueFrom(this.http.post<Tokens>(`${API_BASE}/api/v1/auth/login`, { username, password })));
  }

  /** Restore a session on app start. Never throws. */
  async restore(): Promise<void> { if (sessionStorage.getItem(REFRESH_KEY)) await this.refresh(); }

  /** Single-flight: concurrent 401s share one refresh (refresh tokens rotate, so a second call would trip reuse detection). */
  refresh(): Promise<boolean> {
    this.inflightRefresh ??= this.doRefresh().finally(() => (this.inflightRefresh = null));
    return this.inflightRefresh;
  }

  private async doRefresh(): Promise<boolean> {
    const token = sessionStorage.getItem(REFRESH_KEY);
    if (!token) return false;
    try {
      this.apply(await firstValueFrom(this.http.post<Tokens>(`${API_BASE}/api/v1/auth/refresh`, { refreshToken: token })));
      return true;
    } catch {
      this.clear();
      return false;
    }
  }

  async logout(): Promise<void> {
    const token = sessionStorage.getItem(REFRESH_KEY);
    // Revoke on the server first, while the access token is still attached. Local sign-out happens either way.
    try {
      if (token) await firstValueFrom(this.http.post(`${API_BASE}/api/v1/auth/logout`, { refreshToken: token }));
    } catch (e) {
      console.error('Sign-out could not revoke the session on the server; the refresh token stays valid until it expires.', e);
    } finally {
      this.clear();
    }
  }

  private apply(t: Tokens): void {
    this._access = t.accessToken;
    sessionStorage.setItem(REFRESH_KEY, t.refreshToken);
    this._user.set(t.user);
  }

  private clear(): void { this._access = null; sessionStorage.removeItem(REFRESH_KEY); this._user.set(null); }
}
