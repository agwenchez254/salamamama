import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthStore } from '../../core/auth.store';
import { EntitlementsStore } from '../../core/entitlements.store';

@Component({
  selector: 'ul-login',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="min-h-[100dvh] grid lg:grid-cols-[1.1fr_1fr]">
      <section class="relative hidden lg:flex flex-col justify-between overflow-hidden bg-[oklch(0.2_0.012_165)] p-12 text-[oklch(0.96_0.005_165)] isolate">
        <img src="login-hero.svg" alt="" class="absolute inset-0 -z-10 size-full object-cover" />
        <span class="absolute inset-0 -z-10 bg-gradient-to-b from-[oklch(0.2_0.012_165/.55)] via-transparent to-[oklch(0.2_0.012_165/.85)]" aria-hidden="true"></span>
        <p class="flex items-center gap-2.5 font-semibold tracking-tight"><span class="grid size-8 place-items-center rounded-lg bg-primary text-primary-foreground"><i class="ph ph-heartbeat text-lg"></i></span>UzimaLedger</p>
        <div class="max-w-md">
          <h2 class="text-3xl font-semibold leading-tight tracking-tight">Clinical records, billing and payroll in one audited system.</h2>
          <ul class="mt-8 space-y-4 text-sm text-[oklch(0.78_0.01_165)]">
            <li class="flex gap-3"><i class="ph ph-shield-check text-lg text-[oklch(0.78_0.09_165)]"></i>Every access to a patient record is logged and cannot be edited.</li>
            <li class="flex gap-3"><i class="ph ph-seal-check text-lg text-[oklch(0.78_0.09_165)]"></i>Invoices go to KRA eTIMS in the background, so care is never held up.</li>
            <li class="flex gap-3"><i class="ph ph-toggle-right text-lg text-[oklch(0.78_0.09_165)]"></i>Add modules such as HR and Payroll when you are ready.</li>
          </ul>
        </div>
        <p class="text-xs text-[oklch(0.65_0.01_165)]">Maternal care, billing and HR for Kenyan facilities.</p>
      </section>

      <section class="grid place-items-center px-4 py-10">
        <form class="w-full max-w-sm space-y-5" [formGroup]="form" (ngSubmit)="submit()" novalidate>
          <header class="space-y-1.5">
            <p class="lg:hidden flex items-center gap-2 font-semibold tracking-tight mb-6"><span class="grid size-7 place-items-center rounded-lg bg-primary text-primary-foreground"><i class="ph ph-heartbeat"></i></span>UzimaLedger</p>
            <h1 class="text-2xl font-semibold">Sign in</h1>
            <p class="text-sm text-muted-foreground">Use the account your administrator created for you.</p>
          </header>

          @if (error(); as e) {
            <p role="alert" class="flex items-start gap-2 rounded-lg border border-risk-emergent/30 bg-risk-emergent/5 px-3 py-2.5 text-sm text-risk-emergent"><i class="ph ph-warning-circle mt-0.5 text-base"></i>{{ e }}</p>
          }

          <div class="grid gap-2">
            <label for="username" class="font-medium">Username</label>
            <input id="username" formControlName="username" autocomplete="username" class="w-full" [attr.aria-invalid]="invalid('username')" />
          </div>
          <div class="grid gap-2">
            <label for="password" class="font-medium">Password</label>
            <input id="password" type="password" formControlName="password" autocomplete="current-password" class="w-full" [attr.aria-invalid]="invalid('password')" />
          </div>

          <button type="submit" [disabled]="busy()" class="w-full bg-primary text-primary-foreground">
            {{ busy() ? 'Signing in...' : 'Sign in' }}
          </button>
        </form>
      </section>
    </main>
  `,
})
export class LoginPage {
  private readonly auth = inject(AuthStore);
  private readonly ent = inject(EntitlementsStore);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder).nonNullable;

  readonly form = this.fb.group({ username: ['', Validators.required], password: ['', Validators.required] });
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  invalid(name: 'username' | 'password'): boolean {
    const c = this.form.controls[name];
    return c.invalid && c.touched;
  }

  async submit(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) { this.error.set('Enter your username and password.'); return; }
    this.busy.set(true);
    this.error.set(null);
    try {
      const { username, password } = this.form.getRawValue();
      await this.auth.login(username, password);
      this.ent.reset();
      await this.router.navigate(['/']);
    } catch (e) {
      const status = e instanceof HttpErrorResponse ? e.status : 0;
      // Deliberately vague for credential failures (no account enumeration).
      this.error.set(status === 0 ? 'Cannot reach the server.' : status === 429 || status === 423 ? 'Too many attempts. Try again later.' : 'Sign-in failed. Check your details.');
    } finally {
      this.busy.set(false);
    }
  }
}
