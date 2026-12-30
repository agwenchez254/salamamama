import { LiveAnnouncer } from '@angular/cdk/a11y';
import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthStore } from '../../core/auth.store';
import { problemText } from '../patients/patients.api';
import { Asset, Employee, HrApi } from './hr.api';

type Panel = { id: string; kind: 'assign' | 'return' } | null;

@Component({
  selector: 'ul-assets',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="mb-1 text-2xl font-semibold">Assets</h1>
    <p class="mb-5 text-sm text-muted-foreground">Company equipment and who holds it. An employee cannot exit while holding an asset.</p>

    @if (message(); as m) { <p role="status" class="mb-3 rounded-lg border border-risk-routine/30 bg-risk-routine/5 px-3 py-2.5 text-sm text-risk-routine">{{ m }}</p> }
    @if (error(); as e) { <p role="alert" class="mb-3 text-sm text-risk-emergent">{{ e }}</p> }

    @if (canEdit()) {
      <details class="surface mb-5 p-4">
        <summary class="cursor-pointer text-sm font-medium">Register an asset</summary>
        <form [formGroup]="form" (ngSubmit)="register()" class="mt-4 grid gap-4 sm:grid-cols-2" novalidate>
          <div class="grid gap-2"><label for="tag" class="font-medium">Asset tag</label>
            <input id="tag" formControlName="assetTag" [attr.aria-invalid]="bad('assetTag')" /></div>
          <div class="grid gap-2"><label for="ser" class="font-medium">Serial number <span class="font-normal text-muted-foreground">(optional)</span></label>
            <input id="ser" formControlName="serialNo" /></div>
          <div class="grid gap-2"><label for="cat" class="font-medium">Category</label>
            <input id="cat" formControlName="category" placeholder="Laptop, phone, ID badge" [attr.aria-invalid]="bad('category')" /></div>
          <div class="grid gap-2"><label for="dsc" class="font-medium">Description</label>
            <input id="dsc" formControlName="description" [attr.aria-invalid]="bad('description')" /></div>
          @if (formError(); as fe) { <p role="alert" class="text-sm text-risk-emergent sm:col-span-2">{{ fe }}</p> }
          <div class="sm:col-span-2"><button type="submit" class="bg-primary text-primary-foreground" [disabled]="busy()">{{ busy() ? 'Saving...' : 'Register asset' }}</button></div>
        </form>
      </details>
    }

    <div class="overflow-x-auto rounded-lg border border-border bg-card">
      <table class="w-full text-left text-sm">
        <caption class="sr-only">Company assets</caption>
        <thead class="bg-muted">
          <tr><th scope="col" class="p-3">Tag</th><th scope="col" class="p-3">Description</th><th scope="col" class="p-3">Category</th><th scope="col" class="p-3">Status</th>
              @if (canEdit()) { <th scope="col" class="p-3 text-right">Action</th> }</tr>
        </thead>
        <tbody>
          @if (loading()) {
            @for (n of [1, 2, 3]; track n) { <tr class="border-t border-border" aria-hidden="true"><td [attr.colspan]="canEdit() ? 5 : 4" class="p-3"><div class="skeleton h-5 w-full"></div></td></tr> }
          }
          @for (a of rows(); track a.id) {
            <tr class="border-t border-border">
              <td class="num p-3">{{ a.assetTag }}</td>
              <th scope="row" class="p-3 font-normal">{{ a.description }}@if (a.serialNo) { <span class="block text-xs text-muted-foreground">Serial {{ a.serialNo }}</span> }</th>
              <td class="p-3">{{ a.category }}</td>
              <td class="p-3"><span class="inline-flex items-center gap-1.5" [class]="a.status === 'AVAILABLE' ? 'text-risk-routine' : 'text-risk-elevated'">
                <i class="ph-fill" [class]="a.status === 'AVAILABLE' ? 'ph-check-circle' : 'ph-user-circle'" aria-hidden="true"></i>{{ a.status === 'AVAILABLE' ? 'Available' : 'Assigned' }}</span></td>
              @if (canEdit()) {
                <td class="whitespace-nowrap p-3 text-right">
                  @if (a.status === 'AVAILABLE') {
                    <button type="button" (click)="open(a.id, 'assign')" [attr.aria-label]="'Assign ' + a.assetTag">Assign</button>
                  } @else {
                    <button type="button" (click)="open(a.id, 'return')" [attr.aria-label]="'Return ' + a.assetTag">Return</button>
                  }
                </td>
              }
            </tr>
            @if (panel()?.id === a.id) {
              <tr class="bg-muted/40"><td [attr.colspan]="5" class="p-3">
                @if (panel()?.kind === 'assign') {
                  <div class="flex flex-wrap items-end gap-3">
                    <div class="grid gap-2"><label [attr.for]="'emp-' + a.id" class="font-medium text-[.8125rem]">Assign to</label>
                      <select [id]="'emp-' + a.id" #sel>
                        <option value="">Choose an employee</option>
                        @for (e of activeEmployees(); track e.id) { <option [value]="e.id">{{ e.fullName }} ({{ e.employeeNo }})</option> }
                      </select></div>
                    <button type="button" class="bg-primary text-primary-foreground" [disabled]="busy() || !sel.value" (click)="assign(a, sel.value)">Assign</button>
                    <button type="button" class="bare text-sm text-muted-foreground underline" (click)="panel.set(null)">Cancel</button>
                  </div>
                } @else {
                  <div class="flex flex-wrap items-end gap-3">
                    <div class="grid gap-2"><label [attr.for]="'note-' + a.id" class="font-medium text-[.8125rem]">Condition on return <span class="font-normal text-muted-foreground">(optional)</span></label>
                      <input [id]="'note-' + a.id" #note maxlength="300" placeholder="Good, screen scratched" /></div>
                    <button type="button" class="bg-primary text-primary-foreground" [disabled]="busy()" (click)="giveBack(a, note.value)">Mark returned</button>
                    <button type="button" class="bare text-sm text-muted-foreground underline" (click)="panel.set(null)">Cancel</button>
                  </div>
                }
              </td></tr>
            }
          } @empty {
            @if (!loading()) { <tr><td [attr.colspan]="canEdit() ? 5 : 4" class="p-6 text-center text-muted-foreground">No assets registered yet.@if (canEdit()) { Use Register an asset above. }</td></tr> }
          }
        </tbody>
      </table>
    </div>
  `,
})
export class AssetsPage implements OnInit {
  private readonly api = inject(HrApi);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly auth = inject(AuthStore);

  readonly rows = signal<Asset[]>([]);
  private readonly employees = signal<Employee[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly formError = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly panel = signal<Panel>(null);
  private readonly touched = signal(false);

  protected readonly canEdit = computed(() => this.auth.hasAnyRole('HR_MANAGER'));
  protected readonly activeEmployees = computed(() => this.employees().filter((e) => e.status === 'ACTIVE'));

  readonly form = this.fb.group({
    assetTag: ['', Validators.required], serialNo: [''], category: ['', Validators.required], description: ['', Validators.required],
  });

  ngOnInit(): void {
    this.load();
    if (this.canEdit()) this.api.employees().subscribe({ next: (e) => this.employees.set(e), error: () => this.employees.set([]) });
  }

  protected bad(name: 'assetTag' | 'category' | 'description'): boolean { return this.touched() && this.form.controls[name].invalid; }

  open(id: string, kind: 'assign' | 'return'): void { this.panel.set(this.panel()?.id === id && this.panel()?.kind === kind ? null : { id, kind }); }

  load(): void {
    this.api.assets().subscribe({
      next: (r) => { this.rows.set(r); this.loading.set(false); },
      error: (e) => { this.loading.set(false); this.error.set(problemText(e, 'Could not load assets.')); },
    });
  }

  register(): void {
    this.touched.set(true);
    if (this.form.invalid) { this.formError.set('Tag, category and description are required.'); return; }
    const v = this.form.getRawValue();
    this.busy.set(true);
    this.formError.set(null);
    this.api.registerAsset({ assetTag: v.assetTag.trim(), serialNo: v.serialNo.trim() || null, category: v.category.trim(), description: v.description.trim() }).subscribe({
      next: (a) => { this.busy.set(false); this.touched.set(false); this.form.reset(); this.done(`Registered ${a.assetTag}.`); this.load(); },
      error: (e) => { this.busy.set(false); this.formError.set(problemText(e, 'Could not register the asset.')); },
    });
  }

  assign(a: Asset, employeeId: string): void {
    this.run(this.api.assign(a.id, employeeId), `${a.assetTag} assigned.`);
  }
  giveBack(a: Asset, note: string): void {
    this.run(this.api.returnAsset(a.id, note.trim() || null), `${a.assetTag} returned.`);
  }

  private run(call: import('rxjs').Observable<unknown>, ok: string): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: () => { this.busy.set(false); this.panel.set(null); this.done(ok); this.load(); },
      // A 409 means the asset changed hands meanwhile: show the reason and refresh.
      error: (e) => { this.busy.set(false); this.error.set(problemText(e, 'Could not update the asset.')); this.load(); },
    });
  }

  private done(text: string): void { this.message.set(text); void this.announcer.announce(text); }
}
