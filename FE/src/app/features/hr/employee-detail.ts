import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthStore } from '../../core/auth.store';
import { problemText } from '../patients/patients.api';
import { Asset, AssetAssignment, Checklist, Employee, HrApi } from './hr.api';

const STATUS: Record<string, { label: string; cls: string }> = {
  ACTIVE: { label: 'Active', cls: 'text-risk-routine' },
  OFFBOARDING: { label: 'Offboarding', cls: 'text-risk-elevated' },
  EXITED: { label: 'Exited', cls: 'text-muted-foreground' },
};

@Component({
  selector: 'ul-employee-detail',
  imports: [RouterLink, DatePipe, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/hr/employees" class="text-sm text-muted-foreground hover:text-foreground"><i class="ph ph-arrow-left align-[-2px]" aria-hidden="true"></i> All employees</a>

    @if (loadError(); as e) {
      <p role="alert" class="mt-4 text-risk-emergent">{{ e }}</p>
    } @else if (emp(); as e) {
      <header class="mt-4 mb-6 flex flex-wrap items-center gap-4">
        <span class="grid size-14 place-items-center rounded-full bg-accent text-lg font-semibold text-primary ring-1 ring-border" aria-hidden="true">{{ initials(e.fullName) }}</span>
        <div class="grow">
          <h1 class="text-2xl font-semibold">{{ e.fullName }}</h1>
          <p class="text-sm text-muted-foreground"><span class="num">{{ e.employeeNo }}</span> · {{ e.jobTitle || 'No job title' }}@if (e.department) { · {{ e.department }} }</p>
        </div>
        <span class="text-sm font-medium" [class]="st(e.status).cls">{{ st(e.status).label }}</span>
      </header>

      @if (message(); as m) { <p role="status" class="mb-4 rounded-lg border border-risk-routine/30 bg-risk-routine/5 px-3 py-2.5 text-sm text-risk-routine">{{ m }}</p> }
      @if (error(); as er) { <p role="alert" class="mb-4 text-sm text-risk-emergent">{{ er }}</p> }

      <div class="grid items-start gap-6 lg:grid-cols-[1.1fr_1fr] lg:gap-8">
        <section class="surface p-5" aria-labelledby="onb">
          <div class="mb-3 flex items-baseline justify-between gap-3">
            <h2 id="onb" class="text-sm font-medium">Onboarding checklist</h2>
            @if (total() > 0) { <span class="num text-xs text-muted-foreground">{{ done() }} of {{ total() }} done</span> }
          </div>
          @if (total() > 0) {
            <div class="mb-4 h-1.5 overflow-hidden rounded-full bg-muted" aria-hidden="true"><div class="h-full rounded-full bg-primary transition-[width] duration-500" [style.width.%]="(done() / total()) * 100"></div></div>
          }
          @if (checklistsLoading()) {
            <div class="space-y-2" aria-hidden="true"><div class="skeleton h-10 w-full"></div><div class="skeleton h-10 w-full"></div><div class="skeleton h-10 w-full"></div></div>
          } @else {
            <ul class="divide-y divide-border text-sm">
              @for (list of checklists(); track list.id) {
                @for (it of list.items; track it.id) {
                  <li class="flex items-center gap-3 py-2.5">
                    <button type="button" class="bare grid size-6 shrink-0 place-items-center rounded-md border border-input"
                            [class]="it.checked ? 'bg-primary text-primary-foreground border-primary' : ''"
                            [disabled]="it.checked || !canTick() || busyItem() === it.id" role="checkbox" [attr.aria-checked]="it.checked"
                            [attr.aria-label]="(it.checked ? 'Done: ' : 'Mark done: ') + it.label" (click)="tick(it.id, it.label)">
                      @if (it.checked) { <i class="ph-fill ph-check text-xs" aria-hidden="true"></i> }
                    </button>
                    <span class="grow" [class.text-muted-foreground]="it.checked">{{ it.label }}</span>
                    @if (it.checkedAt) { <span class="text-xs text-muted-foreground">{{ it.checkedAt | date: 'mediumDate' }}</span> }
                  </li>
                }
              } @empty { <li class="py-3 text-muted-foreground">No checklist exists for this employee.</li> }
            </ul>
            @if (!canTick()) { <p class="mt-3 text-xs text-muted-foreground">Your role can view the checklist but not tick items.</p> }
          }
        </section>

        <div class="space-y-6">
          <section class="surface p-5" aria-labelledby="cus">
            <h2 id="cus" class="mb-3 text-sm font-medium">Assets in custody</h2>
            @if (custodyLoading()) {
              <div class="space-y-2" aria-hidden="true"><div class="skeleton h-10 w-full"></div><div class="skeleton h-10 w-full"></div></div>
            } @else {
              <ul class="divide-y divide-border text-sm">
                @for (a of custody(); track a.id) {
                  <li class="flex items-start justify-between gap-3 py-2.5">
                    <span>{{ assetName(a.assetId) }}<span class="block text-xs text-muted-foreground">Assigned {{ a.assignedAt | date: 'mediumDate' }}@if (a.returnedAt) { · returned {{ a.returnedAt | date: 'mediumDate' }} }@if (a.conditionNote) { · {{ a.conditionNote }} }</span></span>
                    <span class="inline-flex items-center gap-1.5 whitespace-nowrap text-xs" [class]="a.returnedAt ? 'text-risk-routine' : 'text-risk-elevated'">
                      <i class="ph-fill" [class]="a.returnedAt ? 'ph-check-circle' : 'ph-hourglass-medium'" aria-hidden="true"></i>{{ a.returnedAt ? 'Returned' : 'Held' }}
                    </span>
                  </li>
                } @empty { <li class="py-3 text-muted-foreground">No company assets assigned.</li> }
              </ul>
              @if (heldCount() > 0) { <p class="mt-3 text-xs text-muted-foreground">{{ heldCount() }} still held. Return them from the Assets page before this employee can exit.</p> }
            }
          </section>

          @if (auth.hasAnyRole('HR_MANAGER')) {
            <section class="surface p-5" aria-labelledby="off">
              <h2 id="off" class="text-sm font-medium">Offboarding</h2>
              @switch (e.status) {
                @case ('ACTIVE') {
                  <p class="mb-4 mt-1 text-sm text-muted-foreground">Starting offboarding marks this employee as leaving. They stay on payroll until the exit is completed.</p>
                  <button type="button" class="btn" [disabled]="offBusy()" (click)="start()">{{ offBusy() ? 'Starting...' : 'Start offboarding' }}</button>
                }
                @case ('OFFBOARDING') {
                  <p class="mb-3 mt-1 text-sm text-muted-foreground">The exit cannot be completed while the employee still holds company assets. This cannot be undone.</p>
                  @if (heldCount() > 0) { <p class="mb-3 flex items-center gap-2 text-sm text-risk-elevated"><i class="ph-fill ph-warning" aria-hidden="true"></i>{{ heldCount() }} asset(s) not yet returned.</p> }
                  <div class="grid gap-2">
                    <label for="exit" class="font-medium text-[.8125rem]">Last working day <span class="font-normal text-muted-foreground">(optional, defaults to today)</span></label>
                    <input id="exit" type="date" [(ngModel)]="exitedOn" name="exit" />
                  </div>
                  @if (confirming()) {
                    <div role="alertdialog" aria-label="Confirm exit" class="mt-4 rounded-lg border border-risk-urgent/30 bg-risk-urgent/5 p-3 text-sm">
                      <p class="mb-3">Complete the exit for {{ e.fullName }}? The record becomes read only.</p>
                      <div class="flex gap-2">
                        <button type="button" class="bg-primary text-primary-foreground" [disabled]="offBusy()" (click)="complete()">{{ offBusy() ? 'Completing...' : 'Yes, complete exit' }}</button>
                        <button type="button" class="bare btn" (click)="confirming.set(false)">Cancel</button>
                      </div>
                    </div>
                  } @else {
                    <div class="mt-4"><button type="button" class="btn" (click)="confirming.set(true)">Complete exit</button></div>
                  }
                }
                @default {
                  <p class="mt-1 text-sm text-muted-foreground">Exited{{ e.exitedOn ? ' on ' + e.exitedOn : '' }}. Nothing more to do.</p>
                }
              }
            </section>
          }
        </div>
      </div>
    } @else {
      <div class="mt-6 space-y-3" aria-hidden="true"><div class="skeleton h-14 w-72"></div><div class="skeleton h-40 w-full"></div></div>
    }
  `,
})
export class EmployeeDetailPage {
  private readonly api = inject(HrApi);
  private readonly announcer = inject(LiveAnnouncer);
  protected readonly auth = inject(AuthStore);

  readonly employeeId = input.required<string>();

  readonly emp = signal<Employee | null>(null);
  readonly loadError = signal<string | null>(null);
  readonly checklists = signal<Checklist[]>([]);
  readonly checklistsLoading = signal(true);
  readonly custody = signal<AssetAssignment[]>([]);
  readonly custodyLoading = signal(true);
  private readonly assets = signal<Asset[]>([]);
  readonly busyItem = signal<string | null>(null);
  readonly offBusy = signal(false);
  readonly confirming = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  exitedOn = '';

  protected readonly canTick = computed(() => this.auth.hasAnyRole('HR_MANAGER', 'LINE_MANAGER'));
  protected readonly total = computed(() => this.checklists().reduce((n, c) => n + c.items.length, 0));
  protected readonly done = computed(() => this.checklists().reduce((n, c) => n + c.items.filter((i) => i.checked).length, 0));
  protected readonly heldCount = computed(() => this.custody().filter((a) => !a.returnedAt).length);

  constructor() {
    effect(() => {
      const id = this.employeeId();
      this.api.employees().subscribe({
        next: (all) => {
          const found = all.find((x) => x.id === id);
          if (found) this.emp.set(found); else this.loadError.set('That employee was not found in this facility.');
        },
        error: (e) => this.loadError.set(problemText(e, 'Could not load this employee.')),
      });
      this.loadChecklists(id);
      this.loadCustody(id);
      if (this.auth.hasAnyRole('HR_MANAGER', 'AUDITOR')) this.api.assets().subscribe({ next: (a) => this.assets.set(a), error: () => this.assets.set([]) });
    });
  }

  protected st(s: string): { label: string; cls: string } { return STATUS[s] ?? STATUS['ACTIVE']; }
  protected initials(n: string): string { return n.split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0]).join('').toUpperCase(); }
  protected assetName(id: string): string {
    const a = this.assets().find((x) => x.id === id);
    return a ? `${a.assetTag}, ${a.description}` : `Asset ${id.slice(0, 8)}`;
  }

  private loadChecklists(id: string): void {
    this.checklistsLoading.set(true);
    this.api.onboarding(id).subscribe({
      next: (c) => { this.checklists.set(c); this.checklistsLoading.set(false); },
      error: (e) => { this.checklistsLoading.set(false); this.checklists.set([]); this.error.set(problemText(e, 'Could not load the onboarding checklist.')); },
    });
  }
  private loadCustody(id: string): void {
    this.custodyLoading.set(true);
    this.api.custody(id).subscribe({
      next: (c) => { this.custody.set(c); this.custodyLoading.set(false); },
      error: () => { this.custody.set([]); this.custodyLoading.set(false); },
    });
  }

  tick(itemId: string, label: string): void {
    this.busyItem.set(itemId);
    this.error.set(null);
    this.api.tick(this.employeeId(), itemId).subscribe({
      next: (updated) => {
        this.busyItem.set(null);
        this.checklists.update((all) => all.map((c) => (c.id === updated.id ? updated : c)));
        void this.announcer.announce(`${label} marked done`);
      },
      error: (e) => { this.busyItem.set(null); this.error.set(problemText(e, 'Could not tick that item.')); },
    });
  }

  start(): void {
    this.offBusy.set(true);
    this.error.set(null);
    this.api.startOffboarding(this.employeeId()).subscribe({
      next: (e) => { this.offBusy.set(false); this.emp.set(e); this.message.set('Offboarding started.'); void this.announcer.announce('Offboarding started'); },
      error: (e) => { this.offBusy.set(false); this.error.set(problemText(e, 'Could not start offboarding.')); },
    });
  }

  complete(): void {
    this.offBusy.set(true);
    this.error.set(null);
    this.api.completeOffboarding(this.employeeId(), this.exitedOn || null).subscribe({
      next: (e) => { this.offBusy.set(false); this.confirming.set(false); this.emp.set(e); this.message.set('Exit completed.'); void this.announcer.announce('Exit completed'); },
      // The server explains a block, for example assets still outstanding.
      error: (e) => { this.offBusy.set(false); this.confirming.set(false); this.error.set(problemText(e, 'Could not complete the exit.')); this.loadCustody(this.employeeId()); },
    });
  }
}
