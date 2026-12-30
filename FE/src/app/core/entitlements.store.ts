import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE } from './environment';
import { Feature, MyEntitlements } from './models';

/**
 * Drives navigation only. Hiding a menu item is a convenience: the server enforces every feature on every call (403),
 * so a stale or tampered client can never reach a module that is not subscribed.
 */
@Injectable({ providedIn: 'root' })
export class EntitlementsStore {
  private readonly http = inject(HttpClient);
  private readonly _features = signal<ReadonlySet<Feature>>(new Set());
  private _loaded = false;
  readonly features = this._features.asReadonly();

  async load(force = false): Promise<void> {
    if (this._loaded && !force) return;
    const me = await firstValueFrom(this.http.get<MyEntitlements>(`${API_BASE}/api/v1/entitlements/me`));
    this._features.set(new Set(me.features));
    this._loaded = true;
  }

  reset(): void { this._features.set(new Set()); this._loaded = false; }
  has(feature: Feature): boolean { return this._features().has(feature); }
}
