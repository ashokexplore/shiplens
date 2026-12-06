import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { Api, problemMessage } from '../core/api';
import { Application, Page } from '../core/models';

/** Entry point: find an application by its Application ID or name, or register a new one (FR1). */
@Component({
  selector: 'riq-applications',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, MatButtonModule, MatFormFieldModule, MatInputModule, MatProgressBarModule],
  template: `
    <div class="page">
      <section class="hero" aria-labelledby="hero-title">
        <div class="hero-text">
          <p class="eyebrow">Delivery insight for every application</p>
          <h1 id="hero-title">Your delivery story, in one place</h1>
          <p class="hero-lead">
            See what each application deployed, what kind of work it was and how it helped the business,
            straight from its repositories. No status requests, no slide decks.
          </p>
          <button mat-flat-button class="hero-button" type="button" (click)="showForm.set(!showForm())"
            [attr.aria-expanded]="showForm()">
            {{ showForm() ? 'Close' : 'Register application' }}
          </button>
        </div>
        <svg class="pulse" viewBox="0 0 420 160" aria-hidden="true" focusable="false">
          <polyline points="0,90 120,90 138,80 156,90 176,90 192,22 210,140 226,90 262,90 282,76 304,90 420,90" />
        </svg>
      </section>

      <ol class="steps" aria-label="How ShipLens works">
        <li class="panel">
          <span class="step-number" aria-hidden="true">1</span>
          <h2>Register</h2>
          <p class="muted">Add your application with its Application ID, name and business area.</p>
        </li>
        <li class="panel">
          <span class="step-number" aria-hidden="true">2</span>
          <h2>Connect</h2>
          <p class="muted">Add its repositories and sign in with a read-only GitHub access token.</p>
        </li>
        <li class="panel">
          <span class="step-number" aria-hidden="true">3</span>
          <h2>See</h2>
          <p class="muted">Open the dashboard for any period: deployments, features and business benefit.</p>
        </li>
      </ol>

      @if (error()) {
        <div class="error-box" role="alert">{{ error() }}</div>
      }
      @if (notice()) {
        <p class="panel notice" role="status">{{ notice() }}</p>
      }

      @if (showForm()) {
        <form class="panel form" (ngSubmit)="register()" #form="ngForm" aria-label="Register application">
          <h2>Register application</h2>
          <div class="row">
            <mat-form-field>
              <mat-label>Application ID</mat-label>
              <input matInput name="appCode" [(ngModel)]="draft.appCode" required maxlength="50"
                pattern="[A-Za-z0-9][A-Za-z0-9_-]*" />
              <mat-hint>Letters, digits, - or _</mat-hint>
            </mat-form-field>
            <mat-form-field>
              <mat-label>Name</mat-label>
              <input matInput name="name" [(ngModel)]="draft.name" required maxlength="200" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>Business area</mat-label>
              <input matInput name="businessArea" [(ngModel)]="draft.businessArea" maxlength="200" />
            </mat-form-field>
            <button mat-flat-button type="submit" [disabled]="form.invalid || saving()">Register</button>
          </div>
        </form>
      }

      <div class="list-head">
        <h2>Applications</h2>
        <p class="muted">Open an application's dashboard by its Application ID, or register a new one.</p>
      </div>

      <form class="row search" (ngSubmit)="load(0)" role="search">
        <mat-form-field subscriptSizing="dynamic" class="grow">
          <mat-label>Application ID or name</mat-label>
          <input matInput name="search" [(ngModel)]="search" />
        </mat-form-field>
        <button mat-stroked-button type="submit">Search</button>
      </form>

      @if (loading()) {
        <mat-progress-bar mode="indeterminate" aria-label="Loading applications" />
      }

      @if (page(); as result) {
        @if (result.content.length === 0) {
          <div class="panel empty">
            No applications found. Register one to start analyzing its repositories.
          </div>
        } @else {
          <div class="panel table-scroll">
            <table class="data">
              <caption>
                {{ result.totalElements }} application{{ result.totalElements === 1 ? '' : 's' }}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Application ID</th>
                  <th scope="col">Name</th>
                  <th scope="col">Business area</th>
                  <th scope="col">Status</th>
                  <th scope="col"><span class="hidden">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                @for (application of result.content; track application.id) {
                  <tr>
                    <th scope="row">
                      <a [routerLink]="['/applications', application.appCode, 'dashboard']">{{ application.appCode }}</a>
                    </th>
                    <td>{{ application.name }}</td>
                    <td>{{ application.businessArea || '—' }}</td>
                    <td>
                      <span class="status" [class.inactive]="!application.active">
                        {{ application.active ? 'Active' : 'Inactive' }}
                      </span>
                    </td>
                    <td class="actions">
                      <a mat-button [routerLink]="['/applications', application.appCode, 'dashboard']"
                        [attr.aria-label]="'Open dashboard of ' + application.appCode">Dashboard</a>
                      <a mat-button [routerLink]="['/applications', application.appCode, 'repositories']"
                        [attr.aria-label]="'Manage repositories of ' + application.appCode">Repositories</a>
                      <button mat-button type="button" [disabled]="saving()" (click)="remove(application)"
                        [attr.aria-label]="'Delete application ' + application.appCode">
                        Delete
                      </button>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
            @if (result.totalPages > 1) {
              <div class="row pager">
                <button mat-button type="button" [disabled]="result.page === 0" (click)="load(result.page - 1)">
                  Previous
                </button>
                <span>Page {{ result.page + 1 }} of {{ result.totalPages }}</span>
                <button mat-button type="button" [disabled]="result.page + 1 >= result.totalPages"
                  (click)="load(result.page + 1)">
                  Next
                </button>
              </div>
            }
          </div>
        }
      }

      <aside class="panel notes" aria-labelledby="notes-title">
        <h2 id="notes-title">Good to know</h2>
        <ul>
          <li><strong>Read-only.</strong> ShipLens reads repository history and never changes your code.</li>
          <li><strong>Your sign-in is yours.</strong> A token you give is used only for your own session.</li>
          <li><strong>Always from the source.</strong> Every number comes from Git history. Scan an
            application's repositories to bring its dashboard up to date.</li>
        </ul>
      </aside>
    </div>
  `,
  styles: `
    .hero {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 24px;
      padding: 40px;
      margin-bottom: 16px;
      border-radius: 16px;
      overflow: hidden;
      color: #ffffff;
      background: linear-gradient(135deg, #0a1b3f 0%, #123a80 60%, #1a56b0 100%);
    }
    .hero-text {
      max-width: 640px;
    }
    .eyebrow {
      font-size: 0.8rem;
      font-weight: 600;
      letter-spacing: 0.1em;
      text-transform: uppercase;
      color: #a9c8f7;
      margin-bottom: 10px;
    }
    .hero h1 {
      font-size: clamp(1.8rem, 3.2vw, 2.5rem);
      line-height: 1.15;
      margin-bottom: 12px;
    }
    .hero-lead {
      font-size: 1.05rem;
      line-height: 1.55;
      color: #d7e3f8;
      margin-bottom: 24px;
    }
    .hero-button {
      --mat-button-filled-container-color: #ffffff;
      --mat-button-filled-label-text-color: #0a1b3f;
      --mdc-filled-button-container-color: #ffffff;
      --mdc-filled-button-label-text-color: #0a1b3f;
    }
    .pulse {
      flex: 0 1 420px;
      min-width: 0;
      height: 160px;
    }
    .pulse polyline {
      fill: none;
      stroke: #7dadf0;
      stroke-width: 4;
      stroke-linejoin: round;
      stroke-linecap: round;
    }
    .steps {
      list-style: none;
      margin: 0 0 28px;
      padding: 0;
      display: grid;
      gap: 16px;
      grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
    }
    .steps li {
      position: relative;
      padding: 20px 20px 16px 76px;
    }
    .steps h2 {
      margin-bottom: 4px;
    }
    .steps p {
      margin: 0;
    }
    .step-number {
      position: absolute;
      left: 20px;
      top: 20px;
      width: 40px;
      height: 40px;
      border-radius: 50%;
      display: flex;
      align-items: center;
      justify-content: center;
      font-weight: 700;
      font-size: 1.1rem;
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
    }
    .list-head {
      margin-bottom: 12px;
    }
    .list-head h2 {
      font-size: 1.3rem;
      margin-bottom: 2px;
    }
    .status {
      display: inline-block;
      padding: 2px 10px;
      border-radius: 999px;
      font-size: 0.85rem;
      font-weight: 600;
      color: var(--mat-sys-primary);
      border: 1px solid var(--mat-sys-primary);
    }
    .status.inactive {
      color: var(--mat-sys-on-surface-variant);
      border-color: var(--mat-sys-outline);
    }
    .notes {
      margin-top: 24px;
      border-left: 4px solid var(--mat-sys-primary);
    }
    .notes ul {
      margin: 0;
      padding-left: 20px;
      line-height: 1.7;
    }
    @media (max-width: 800px) {
      .hero {
        padding: 28px 22px;
      }
      .pulse {
        display: none;
      }
    }
    .form,
    .notice {
      margin-bottom: 16px;
    }
    .actions {
      text-align: right;
      white-space: nowrap;
      padding-top: 2px;
      padding-bottom: 2px;
    }
    .search {
      margin-bottom: 16px;
    }
    .grow {
      flex: 1 1 280px;
    }
    .hidden {
      position: absolute;
      left: -9999px;
    }
    .pager {
      justify-content: flex-end;
      padding-top: 8px;
    }
  `,
})
export class ApplicationsPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);

  protected readonly page = signal<Page<Application> | null>(null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected readonly showForm = signal(false);
  protected search = '';
  protected draft = { appCode: '', name: '', businessArea: '' };

  constructor() {
    this.load(0);
  }

  protected load(page: number): void {
    this.loading.set(true);
    this.error.set('');
    this.api.applications(this.search.trim(), page, 20).subscribe({
      next: (result) => {
        this.page.set(result);
        this.loading.set(false);
      },
      error: (problem) => {
        this.error.set(problemMessage(problem));
        this.loading.set(false);
      },
    });
  }

  /** Deletes an application for good, after the user has confirmed what goes with it. */
  protected remove(application: Application): void {
    const sure = confirm(
      `Delete application ${application.appCode} (${application.name})?\n\n` +
        'This permanently deletes its dashboard, its registered repositories and everything scanned for them. ' +
        'It cannot be undone. The Git repositories on your computer are not touched.',
    );
    if (!sure) {
      return;
    }
    this.saving.set(true);
    this.error.set('');
    this.notice.set('');
    this.api.deleteApplication(application.appCode).subscribe({
      next: () => {
        this.saving.set(false);
        this.notice.set(`Deleted application ${application.appCode}.`);
        const page = this.page();
        // Stay on the page unless its last row has just gone.
        this.load(page && page.content.length === 1 && page.page > 0 ? page.page - 1 : (page?.page ?? 0));
      },
      error: (problem) => {
        this.error.set(problemMessage(problem));
        this.saving.set(false);
      },
    });
  }

  protected register(): void {
    this.saving.set(true);
    this.error.set('');
    this.api
      .registerApplication({
        appCode: this.draft.appCode.trim(),
        name: this.draft.name.trim(),
        businessArea: this.draft.businessArea.trim() || null,
      })
      .subscribe({
        next: (created) => {
          this.saving.set(false);
          void this.router.navigate(['/applications', created.appCode, 'repositories']);
        },
        error: (problem) => {
          this.error.set(problemMessage(problem));
          this.saving.set(false);
        },
      });
  }
}
