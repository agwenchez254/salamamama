import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthStore } from './auth.store';
import { EntitlementsStore } from './entitlements.store';
import { Feature, Role } from './models';

export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthStore);
  return auth.isAuthenticated() ? true : inject(Router).createUrlTree(['/login']);
};

/** Route needs the facility to hold `feature`. Falls back to the home page when it does not. */
export const featureGuard = (feature: Feature): CanActivateFn => async () => {
  const ent = inject(EntitlementsStore);
  await ent.load().catch(() => undefined);
  return ent.has(feature) ? true : inject(Router).createUrlTree(['/']);
};

export const roleGuard = (...roles: Role[]): CanActivateFn => () =>
  inject(AuthStore).hasAnyRole(...roles) ? true : inject(Router).createUrlTree(['/']);
