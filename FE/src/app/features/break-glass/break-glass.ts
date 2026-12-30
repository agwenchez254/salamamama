import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthStore } from '../../core/auth.store';
import { problemText } from '../patients/patients.api';
import { BreakGlassApi, Grant } from './breakglass.api';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const uuid = (c: AbstractControl<string>): ValidationErrors | null => (UUID.test(c.value.trim()) ? null : { uuid: true });
const MIN = 20;
const MAX = 1000;

/**
 * Emergency access outside the usual facility scope. Clinicians request it with a stated reason; admins review each use afterwards.
 * The server records every request, so the page says so plainly before anyone submits.
 */
@Component({
  selector: 'ul-break-glass',
  imports: [ReactiveFormsModule, RouterLink, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-2xl font-semibold mb-1">Emergency access</h1>

    @if (isClinician()) {
      <p class="mb-4 text-sm text-muted-foreground">Use this only when a patient needs urgent care and you cannot open their record the normal way.</p>

      <div class="mb-6 flex items-start gap-3 rounded-lg border border-risk-urgent/30 bg-risk-urgent/5 p-4 text-sm" role="note">
        <i class="ph-fill ph-warning mt-0.5 text-risk-urgent" aria-hidden="true"></i>
        <p>This access is <strong>recorded and reviewed</strong> by an administrator. Give a clear, honest reason. Access ends automatically after a short time.</p>
      </div>

      @if (grant(); as g) {
        <section class="surface p-5" aria-labelledby="gr" role="status">
          <h2 id="gr" class="flex items-center gap-2 text-sm font-medium"><i class="ph-fill ph-check-circle text-risk-routine" aria-hidden="true"></i>Access granted</h2>
          <dl class="mt-3 grid grid-cols-[8rem_1fr] gap-y-2 text-sm">
            <dt class="text-muted-foreground">Patient ID</dt><dd class="num break-all">{{ g.patientId }}</dd>
            <dt class="text-muted-foreground">Granted</dt><dd>{{ g.grantedAt | date: 'medium' }}</dd>
            <dt class="text-muted-foreground">Ends</dt><dd>{{ g.expiresAt | date: 'medium' }} <span class="text-muted-foreground">({{ remaining() }})</span></dd>
            <dt class="text-muted-foreground">Your reason</dt><dd>{{ g.justification }}</dd>
          </dl>
          <div class="mt-4 flex flex-wrap gap-2">
            <a [routerLink]="['/patients', g.patientId]" class="btn"><i class="ph ph-user" aria-hidden="true"></i> Open patient</a>
            <a [routerLink]="['/maternal/patients', g.patientId]" class="btn"><i class="ph ph-baby" aria-hidden="true"></i> Open maternal record</a>
            <button type="button" class="bare btn" (click)="grant.set(null)">Request for another patient</button>
          </div>
        </section>
      } @else {
        <form [formGroup]="form" (ngSubmit)="submit()" class="surface grid max-w-xl gap-4 p-5" novalidate>
          <div class="grid gap-2">
            <label for="bp" class="font-medium">Patient ID</label>
            <input id="bp" formControlName="patientId" autocomplete="off" [attr.aria-invalid]="idBad()" aria-describedby="bp-err" />
            @if (idBad()) { <p id="bp-err" class="text-xs text-risk-emergent">Enter the patient's ID exactly as shown on their record.</p> }
          </div>
          <div class="grid gap-2">
            <label for="bj" class="font-medium">Why do you need access?</label>
            <textarea id="bj" rows="4" formControlName="justification" [maxlength]="max" [attr.aria-invalid]="reasonBad()" aria-describedby="bj-hint"></textarea>
            <p id="bj-hint" class="flex justify-between text-xs" [class]="reasonBad() ? 'text-risk-emergent' : 'text-muted-foreground'">
              <span>{{ reasonBad() ? 'Write at least ' + min + ' characters.' : 'Be specific, for example the symptoms and why the usual route is not possible.' }}</span>
              <span class="num">{{ len() }} / {{ max }}</span>
            </p>
          </div>
          @if (error(); as e) { <p role="alert" class="text-sm text-risk-emergent">{{ e }}</p> }
          <div><button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">{{ busy() ? 'Requesting...' : 'Request emergency access' }}</button></div>
        </form>
      }
    } @else if (isAdmin()) {
      <p class="mb-4 text-sm text-muted-foreground">Emergency access that has not been reviewed yet. Check each reason, then mark it reviewed.</p>
      @if (error(); as e) { <p role="alert" class="mb-3 text-risk-emergent">{{ e }}</p> }
      <div class="mb-3"><button type="button" class="btn" (click)="load()" [disabled]="loading()"><i class="ph ph-arrows-clockwise" aria-hidden="true"></i> Refresh</button></div>
      <div class="surface overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Emergency access waiting for review</caption>
          <thead class="bg-muted">
            <tr><th scope="col" class="p-3">Granted</th><th scope="col" class="p-3">User ID</th><th scope="col" class="p-3">Patient ID</th><th scope="col" class="p-3">Reason</th><th scope="col" class="p-3 text-right">Action</th></tr>
          </thead>
          <tbody>
            @for (g of pending(); track g.id) {
              <tr class="border-t border-border align-top">
                <td class="p-3 whitespace-nowrap">{{ g.grantedAt | date: 'dd MMM y, HH:mm' }}</td>
                <td class="p-3 num text-xs break-all">{{ g.userId }}</td>
                <td class="p-3 num text-xs break-all">{{ g.patientId }}</td>
                <td class="p-3 max-w-sm">{{ g.justification }}</td>
                <td class="p-3 text-right"><button type="button" class="btn" (click)="review(g)" [disabled]="busyId() === g.id" [attr.aria-label]="'Mark access to patient ' + g.patientId.slice(0, 8) + ' as reviewed'">{{ busyId() === g.id ? 'Saving...' : 'Mark reviewed' }}</button></td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="p-8 text-center text-muted-foreground">{{ loading() ? 'Loading...' : 'Nothing waiting for review.' }}</td></tr>
            }
          </tbody>
        </table>
      </div>
    } @else {
      <p class="text-muted-foreground">Your role does not use emergency access.</p>
    }
  `,
})
export class BreakGlassPage implements OnInit {
  private readonly api = inject(BreakGlassApi);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly destroyRef = inject(DestroyRef);
  private readonly auth = inject(AuthStore);

  protected readonly min = MIN;
  protected readonly max = MAX;
  protected readonly isClinician = () => this.auth.hasAnyRole('OB_GYN', 'MIDWIFE', 'NURSE');
  protected readonly isAdmin = () => !this.isClinician() && this.auth.hasAnyRole('ADMIN');

  readonly form = this.fb.group({ patientId: ['', [uuid]], justification: ['', [Validators.required, Validators.minLength(MIN), Validators.maxLength(MAX)]] });
  readonly grant = signal<Grant | null>(null);
  readonly pending = signal<Grant[]>([]);
  readonly busy = signal(false);
  readonly busyId = signal<string | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly len = signal(0);
  readonly remaining = signal('');
  private readonly submitted = signal(false);

  constructor() {
    this.form.controls.justification.valueChanges.subscribe((v) => this.len.set(v.length));
  }

  ngOnInit(): void {
    if (this.isAdmin()) this.load();
    const t = setInterval(() => this.tick(), 15_000);
    this.destroyRef.onDestroy(() => clearInterval(t));
  }

  idBad(): boolean { return this.submitted() && this.form.controls.patientId.invalid; }
  reasonBad(): boolean { return this.submitted() && this.form.controls.justification.invalid; }

  submit(): void {
    this.submitted.set(true);
    if (this.form.invalid) return;
    const v = this.form.getRawValue();
    this.busy.set(true);
    this.error.set(null);
    this.api.activate(v.patientId.trim(), v.justification.trim()).subscribe({
      next: (g) => { this.busy.set(false); this.grant.set(g); this.tick(); this.form.reset(); this.submitted.set(false); void this.announcer.announce('Emergency access granted'); },
      error: (e) => { this.busy.set(false); this.error.set(problemText(e, 'Could not grant emergency access.')); },
    });
  }

  load(): void {
    this.loading.set(true);
    this.api.pending().subscribe({
      next: (r) => { this.pending.set(r); this.error.set(null); this.loading.set(false); },
      error: (e) => { this.loading.set(false); this.error.set(problemText(e, 'Could not load pending reviews.')); },
    });
  }

  review(g: Grant): void {
    this.busyId.set(g.id);
    this.api.review(g.id).subscribe({
      next: () => { this.busyId.set(null); this.pending.update((l) => l.filter((x) => x.id !== g.id)); void this.announcer.announce('Marked as reviewed'); },
      error: (e) => { this.busyId.set(null); this.error.set(problemText(e, 'Could not mark this as reviewed.')); this.load(); },
    });
  }

  private tick(): void {
    const g = this.grant();
    if (!g) return;
    const mins = Math.round((new Date(g.expiresAt).getTime() - Date.now()) / 60_000);
    this.remaining.set(mins <= 0 ? 'ended' : mins === 1 ? '1 minute left' : `${mins} minutes left`);
  }
}
