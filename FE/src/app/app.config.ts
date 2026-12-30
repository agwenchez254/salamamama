import { ApplicationConfig, inject, provideBrowserGlobalErrorListeners, provideAppInitializer } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { routes } from './app.routes';
import { authInterceptor } from './core/auth.interceptor';
import { AuthStore } from './core/auth.store';
import { ModeService } from './core/mode';
import { applyTheme, loadTheme } from './core/themes';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    provideHttpClient(withInterceptors([authInterceptor])),
    provideAppInitializer(() => { inject(ModeService); applyTheme(loadTheme()); }),        // saved accent and sidebar, before first paint
    provideAppInitializer(() => inject(AuthStore).restore()),   // keep the session across reloads
  ],
};
