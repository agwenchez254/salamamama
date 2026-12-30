import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { AuthStore } from './auth.store';
import { API_BASE } from './environment';

const isAuthCall = (url: string) => url.includes('/api/v1/auth/login') || url.includes('/api/v1/auth/refresh');

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(API_BASE)) return next(req);
  const auth = inject(AuthStore);
  const router = inject(Router);
  const withToken = (r: HttpRequest<unknown>) => (auth.accessToken ? r.clone({ setHeaders: { Authorization: `Bearer ${auth.accessToken}` } }) : r);

  return next(withToken(req)).pipe(
    catchError((err: HttpErrorResponse) => {
      if (err.status !== 401 || isAuthCall(req.url)) return throwError(() => err);
      // Expired access token: refresh once and replay; otherwise send the user to sign in.
      return from(auth.refresh()).pipe(
        switchMap((ok) => {
          if (ok) return next(withToken(req));
          void router.navigate(['/login']);
          return throwError(() => err);
        }),
      );
    }),
  );
};
