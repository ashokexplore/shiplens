import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Observable, forkJoin } from 'rxjs';
import { Api, problemMessage } from '../core/api';
import { LabelPipe } from '../core/format';
import { ComponentArea, GitHost, Repository, Scan } from '../core/models';
import { AppNav } from '../shared/app-nav';

const POLL_MS = 2000;

/**
 * Repositories of an application: add as many as the application has (FR1), scan (FR2), scan
 * history, components, and remove or add back at any time. The dashboard combines every
 * repository that has not been removed.
 */
@Component({
  selector: 'riq-repositories',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    AppNav,
    LabelPipe,
  ],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>Repositories</h1>
          <p class="muted">
            Application ID {{ appCode() }} · an application can have any number of repositories; the dashboard
            combines them all
          </p>
        </div>
        <button mat-flat-button type="button" (click)="showForm.set(!showForm())" [attr.aria-expanded]="showForm()">
          {{ showForm() ? 'Close' : 'Add repository' }}
        </button>
      </div>

      <riq-app-nav [appCode]="appCode()" />

      @if (error()) {
        <div class="error-box" role="alert">{{ error() }}</div>
      }
      @if (notice()) {
        <p class="panel notice" role="status">{{ notice() }}</p>
      }

      @if (showForm()) {
        <form class="panel form" (ngSubmit)="register()" #form="ngForm" aria-label="Add repository">
          <h2>Add repository</h2>
          <fieldset class="source">
            <legend class="muted">Where is the repository?</legend>
            <label>
              <input type="radio" name="source" value="local" [(ngModel)]="draft.source" />
              A folder on this computer
            </label>
            <label>
              <input type="radio" name="source" value="link" [(ngModel)]="draft.source" />
              A link on {{ hostNames() }}
            </label>
          </fieldset>
          @if (draft.source === 'local') {
            <p class="muted">The repository must already be cloned on this computer. ShipLens only reads it.</p>
          } @else {
            <p class="muted">
              Nothing to clone: each scan fetches the repository's history (no working files) into a folder ShipLens
              keeps itself. A private repository needs a sign-in, below.
            </p>
          }
          <div class="row">
            @if (draft.source === 'local') {
              <mat-form-field class="wide">
                <mat-label>Local folder</mat-label>
                <input matInput name="localPath" [(ngModel)]="draft.localPath" required maxlength="1000"
                  placeholder="C:\\Repos\\orders-service" />
                <mat-hint>The folder that contains .git</mat-hint>
              </mat-form-field>
            } @else {
              <mat-form-field class="wide">
                <mat-label>Repository link</mat-label>
                <input matInput name="remoteUrl" [(ngModel)]="draft.remoteUrl" required maxlength="1000"
                  placeholder="https://github.com/owner/repository" />
                <mat-hint>Just the link, with no user name or token in it</mat-hint>
              </mat-form-field>
            }
            <mat-form-field>
              <mat-label>Branch</mat-label>
              <input matInput name="branchName" [(ngModel)]="draft.branchName" required maxlength="255" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>Name (optional)</mat-label>
              <input matInput name="name" [(ngModel)]="draft.name" maxlength="200" />
            </mat-form-field>
            <button mat-flat-button type="submit" [disabled]="form.invalid || busy()">Add</button>
          </div>
        </form>
      }

      @if (hosts().length && (hasLinked() || (showForm() && draft.source === 'link'))) {
        <section class="panel form" aria-labelledby="signin-title">
          <h2 id="signin-title">Sign-in for repository links</h2>
          @if (windowSignIn()) {
            <p class="muted">
              Needed for private repositories. Sign in opens the host's own sign-in window on this computer, where you
              sign in as usual. Nothing is typed into ShipLens, and ShipLens forgets the sign-in when
              it stops.
            </p>
          } @else {
            <p class="muted">
              Needed for private repositories. Paste a read-only access token of your own (for GitHub: a fine-grained
              token with Contents read-only, authorized for your organization's single sign-on if it uses one). It is used only for
              the scans you start, is never shown to anyone, and is forgotten when you close ShipLens or stay away
              for a while.
            </p>
          }
          @for (host of hosts(); track host.host) {
            <div class="row">
              <strong class="host">{{ host.host }}</strong>
              @if (host.signedIn) {
                <span class="badge tone-positive">SIGNED IN</span>
                <span class="spacer"></span>
                <button mat-button type="button" [disabled]="busy()" (click)="signOut(host.host)">Sign out</button>
              } @else if (waitingFor() === host.host) {
                <span class="muted" role="status">
                  A sign-in window has opened on this computer. Finish signing in there.
                </span>
              } @else if (host.windowAvailable) {
                <button mat-flat-button type="button" [disabled]="busy()" (click)="signInThroughWindow(host.host)">
                  Sign in
                </button>
                <span class="spacer"></span>
                <button mat-button type="button" [disabled]="busy()" (click)="toggleToken(host.host)">
                  {{ tokenFor() === host.host ? 'Hide access token' : 'Use an access token instead' }}
                </button>
              }
            </div>
            @if (waitingFor() === host.host) {
              <mat-progress-bar mode="indeterminate" [attr.aria-label]="'Waiting for the sign-in to ' + host.host" />
            }
            @if (!host.signedIn && (!host.windowAvailable || tokenFor() === host.host) && waitingFor() !== host.host) {
              <form class="row" (ngSubmit)="signIn(host.host)" [attr.aria-label]="'Sign in to ' + host.host + ' with a token'">
                <mat-form-field class="wide" subscriptSizing="dynamic">
                  <mat-label>Read-only access token</mat-label>
                  <input matInput type="password" autocomplete="off" [name]="'token-' + host.host"
                    [(ngModel)]="tokens[host.host]" required maxlength="255" />
                </mat-form-field>
                <button mat-stroked-button type="submit" [disabled]="busy() || !tokens[host.host]">Sign in</button>
              </form>
            }
          }
        </section>
      }

      @if (loading()) {
        <mat-progress-bar mode="indeterminate" aria-label="Loading repositories" />
      }

      @if (!loading() && active().length === 0) {
        <div class="panel empty">This application has no repositories yet. Add one to see it on the dashboard.</div>
      }

      @for (repository of active(); track repository.id) {
        <section class="panel repo" [attr.aria-labelledby]="'repo-' + repository.id">
          <div class="row">
            <div>
              <h2 [id]="'repo-' + repository.id">{{ repository.name }}</h2>
              <p class="path muted">
                @if (repository.remote) {
                  {{ repository.remoteUrl }} · fetched by ShipLens · branch {{ repository.branchName }}
                } @else {
                  {{ repository.localPath }} · branch {{ repository.branchName }}
                }
              </p>
              <p class="muted">
                @if (repository.lastScannedAt) {
                  Last scanned {{ repository.lastScannedAt | date: 'd MMM y, HH:mm' }}
                } @else {
                  Not scanned yet
                }
              </p>
            </div>
            <span class="spacer"></span>
            <button mat-flat-button type="button" [disabled]="isScanning(repository.id)"
              (click)="scan(repository, 'INCREMENTAL')">
              Scan new commits
            </button>
            <button mat-stroked-button type="button" [disabled]="isScanning(repository.id)"
              (click)="scan(repository, 'FULL')">
              Full rescan
            </button>
            <button mat-button type="button" (click)="toggleComponents(repository.id)"
              [attr.aria-expanded]="openComponents() === repository.id">
              Components
            </button>
            <button mat-button type="button" [disabled]="busy() || isScanning(repository.id)"
              (click)="remove(repository)">
              Remove
            </button>
          </div>

          @if (isScanning(repository.id)) {
            <mat-progress-bar mode="indeterminate" aria-label="Scan in progress" />
          }

          @if (scans()[repository.id]?.length) {
            <div class="table-scroll">
              <table class="data">
                <caption class="muted">
                  Recent scans
                </caption>
                <thead>
                  <tr>
                    <th scope="col">Requested</th>
                    <th scope="col">Type</th>
                    <th scope="col">Status</th>
                    <th scope="col" class="num">Commits</th>
                    <th scope="col" class="num">File changes</th>
                    <th scope="col">Note</th>
                  </tr>
                </thead>
                <tbody>
                  @for (scan of scans()[repository.id]; track scan.id) {
                    <tr>
                      <td>{{ scan.requestedAt | date: 'd MMM y, HH:mm' }}</td>
                      <td>{{ scan.scanType | label }}</td>
                      <td>
                        <span class="badge" [class]="scanTone(scan)">{{ scan.status }}</span>
                      </td>
                      <td class="num">{{ scan.commitsScanned }}</td>
                      <td class="num">{{ scan.filesScanned }}</td>
                      <td>{{ scan.errorMessage || '' }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }

          @if (openComponents() === repository.id) {
            <div class="components">
              <h3>Components</h3>
              <p class="muted">
                Components give folders a business name, used to describe where work happened. Top-level folders are added
                automatically after a scan.
              </p>
              <form class="row" (ngSubmit)="addComponent(repository.id)" #componentForm="ngForm"
                aria-label="Add component">
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>Name</mat-label>
                  <input matInput name="componentName" [(ngModel)]="componentDraft.name" required maxlength="200" />
                </mat-form-field>
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>Folder path</mat-label>
                  <input matInput name="componentPath" [(ngModel)]="componentDraft.path" required maxlength="1000"
                    placeholder="src/orders" />
                </mat-form-field>
                <button mat-stroked-button type="submit" [disabled]="componentForm.invalid">Add component</button>
              </form>
              @if (components().length === 0) {
                <p class="muted">No components yet.</p>
              } @else {
                <div class="table-scroll">
                  <table class="data">
                    <thead>
                      <tr>
                        <th scope="col">Name</th>
                        <th scope="col">Folder</th>
                        <th scope="col">Source</th>
                        <th scope="col">Status</th>
                        <th scope="col"><span class="hidden">Actions</span></th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (component of components(); track component.id) {
                        <tr>
                          <th scope="row">{{ component.name }}</th>
                          <td class="path">{{ component.path }}</td>
                          <td>{{ component.source | label }}</td>
                          <td>{{ component.active ? 'Active' : 'Inactive' }}</td>
                          <td>
                            <button mat-button type="button" (click)="toggleActive(component)">
                              {{ component.active ? 'Deactivate' : 'Activate' }}
                            </button>
                          </td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              }
            </div>
          }
        </section>
      }

      @if (removed().length) {
        <section class="panel repo" aria-labelledby="removed-title">
          <h2 id="removed-title">Removed repositories</h2>
          <p class="muted">
            Left out of the dashboard. Their scanned history is kept, so adding one back needs no new scan.
          </p>
          <div class="table-scroll">
            <table class="data">
              <thead>
                <tr>
                  <th scope="col">Repository</th>
                  <th scope="col">Folder or link</th>
                  <th scope="col">Branch</th>
                  <th scope="col"><span class="hidden">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                @for (repository of removed(); track repository.id) {
                  <tr>
                    <th scope="row">{{ repository.name }}</th>
                    <td class="path">{{ repository.remote ? repository.remoteUrl : repository.localPath }}</td>
                    <td>{{ repository.branchName }}</td>
                    <td>
                      <button mat-button type="button" [disabled]="busy()" (click)="restore(repository)">
                        Add back
                      </button>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </section>
      }
    </div>
  `,
  styles: `
    .form,
    .repo,
    .notice {
      margin-bottom: 16px;
    }
    .wide {
      flex: 1 1 360px;
    }
    .source {
      border: 0;
      padding: 0;
      margin: 0 0 8px;
      display: flex;
      flex-wrap: wrap;
      gap: 4px 24px;
    }
    .source legend {
      padding: 0;
      margin-bottom: 4px;
    }
    .host {
      min-width: 140px;
    }
    .path {
      font-family: ui-monospace, Consolas, monospace;
      font-size: 0.85rem;
      word-break: break-all;
    }
    h2 {
      margin-bottom: 4px;
    }
    h3 {
      font-size: 0.95rem;
      margin: 0 0 4px;
    }
    .components {
      margin-top: 16px;
      padding-top: 16px;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    table {
      margin-top: 12px;
    }
    .hidden {
      position: absolute;
      left: -9999px;
    }
  `,
})
export class RepositoriesPage {
  private readonly api = inject(Api);

  readonly appCode = input.required<string>();

  protected readonly repositories = signal<Repository[]>([]);
  protected readonly active = computed(() => this.repositories().filter((repository) => repository.active));
  protected readonly removed = computed(() => this.repositories().filter((repository) => !repository.active));
  protected readonly scans = signal<Record<number, Scan[]>>({});
  protected readonly components = signal<ComponentArea[]>([]);
  protected readonly openComponents = signal<number | null>(null);
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected readonly showForm = signal(false);
  protected draft = RepositoriesPage.emptyDraft();
  /** Hosts a repository may be fetched from, with whether a sign-in is held. */
  protected readonly hosts = signal<GitHost[]>([]);
  protected readonly hostNames = computed(() => this.hosts().map((host) => host.host).join(' or ') || 'a Git host');
  protected readonly hasLinked = computed(() => this.active().some((repository) => repository.remote));
  /** Whether sign-in opens the host's own window (ShipLens runs on this computer) rather than asking for a token. */
  protected readonly windowSignIn = computed(() => this.hosts().some((host) => host.windowAvailable));
  /** Token fields, by host. Cleared as soon as a token has been sent. */
  protected tokens: Record<string, string> = {};
  /** The host whose sign-in window is open, if any. */
  protected readonly waitingFor = signal('');
  /** The host whose token field is shown, if any. */
  protected readonly tokenFor = signal('');

  private static emptyDraft(): { source: 'local' | 'link'; localPath: string; remoteUrl: string; branchName: string; name: string } {
    return { source: 'local', localPath: '', remoteUrl: '', branchName: 'main', name: '' };
  }
  protected componentDraft = { name: '', path: '' };

  private timer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    effect(() => {
      this.appCode();
      this.load();
    });
    inject(DestroyRef).onDestroy(() => this.stopPolling());
  }

  protected isScanning(repositoryId: number): boolean {
    return (this.scans()[repositoryId] ?? []).some((s) => s.status === 'QUEUED' || s.status === 'RUNNING');
  }

  protected scanTone(scan: Scan): string {
    return scan.status === 'COMPLETED' ? 'tone-positive' : scan.status === 'FAILED' ? 'tone-critical' : 'tone-info';
  }

  protected register(): void {
    this.busy.set(true);
    this.error.set('');
    this.api
      .registerRepository(this.appCode(), {
        ...(this.draft.source === 'link'
          ? { remoteUrl: this.draft.remoteUrl.trim() }
          : { localPath: this.draft.localPath.trim() }),
        branchName: this.draft.branchName.trim(),
        name: this.draft.name.trim() || undefined,
      })
      .subscribe({
        next: (created) => {
          this.busy.set(false);
          this.showForm.set(false);
          this.draft = RepositoriesPage.emptyDraft();
          this.notice.set(`Added ${created.name}. Start a scan to bring its history into the dashboard.`);
          this.load();
        },
        error: (problem) => this.fail(problem),
      });
  }

  protected signInThroughWindow(host: string): void {
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    this.waitingFor.set(host);
    this.api.signInThroughWindow(host).subscribe({
      next: () => {
        this.busy.set(false);
        this.waitingFor.set('');
        this.tokenFor.set('');
        this.notice.set(`Signed in to ${host}. Scan a repository to fetch its history.`);
        this.loadHosts();
      },
      error: (problem) => {
        this.waitingFor.set('');
        this.fail(problem);
      },
    });
  }

  protected toggleToken(host: string): void {
    this.tokenFor.set(this.tokenFor() === host ? '' : host);
  }

  protected signIn(host: string): void {
    const token = (this.tokens[host] ?? '').trim();
    this.tokens[host] = '';
    this.busy.set(true);
    this.error.set('');
    this.api.signIn(host, token).subscribe({
      next: () => {
        this.busy.set(false);
        this.notice.set(`Signed in to ${host}. Scan a repository to fetch its history.`);
        this.loadHosts();
      },
      error: (problem) => this.fail(problem),
    });
  }

  protected signOut(host: string): void {
    this.busy.set(true);
    this.error.set('');
    this.api.signOut(host).subscribe({
      next: () => {
        this.busy.set(false);
        this.notice.set(`Signed out of ${host}. ShipLens has forgotten the sign-in.`);
        this.loadHosts();
      },
      error: (problem) => this.fail(problem),
    });
  }

  private loadHosts(): void {
    this.api.gitHosts().subscribe({ next: (hosts) => this.hosts.set(hosts), error: () => this.hosts.set([]) });
  }

  protected remove(repository: Repository): void {
    const sure = confirm(
      `Remove ${repository.name} from this application?\n\n` +
        'It will no longer count in the dashboard. Its scanned history is kept and you can add it back at any time.',
    );
    if (!sure) {
      return;
    }
    this.change(this.api.removeRepository(repository.id), `Removed ${repository.name}. The dashboard no longer includes it.`);
  }

  protected restore(repository: Repository): void {
    this.change(this.api.restoreRepository(repository.id), `Added ${repository.name} back. The dashboard includes it again.`);
  }

  private change(request: Observable<Repository>, done: string): void {
    this.busy.set(true);
    this.error.set('');
    request.subscribe({
      next: () => {
        this.busy.set(false);
        this.notice.set(done);
        this.load();
      },
      error: (problem) => this.fail(problem),
    });
  }

  protected scan(repository: Repository, type: 'FULL' | 'INCREMENTAL'): void {
    this.error.set('');
    this.api.startScan(repository.id, type).subscribe({
      next: () => {
        this.notice.set(`Scan of ${repository.name} started. This page updates when it finishes.`);
        this.refreshScans();
      },
      error: (problem) => this.fail(problem),
    });
  }

  protected toggleComponents(repositoryId: number): void {
    if (this.openComponents() === repositoryId) {
      this.openComponents.set(null);
      return;
    }
    this.openComponents.set(repositoryId);
    this.loadComponents(repositoryId);
  }

  protected addComponent(repositoryId: number): void {
    this.error.set('');
    this.api.createComponent(repositoryId, this.componentDraft.name.trim(), this.componentDraft.path.trim()).subscribe({
      next: () => {
        this.componentDraft = { name: '', path: '' };
        this.loadComponents(repositoryId);
      },
      error: (problem) => this.fail(problem),
    });
  }

  protected toggleActive(component: ComponentArea): void {
    this.error.set('');
    this.api.updateComponent({ ...component, active: !component.active }).subscribe({
      next: () => this.loadComponents(component.repositoryId),
      error: (problem) => this.fail(problem),
    });
  }

  private load(): void {
    this.loadHosts();
    this.loading.set(true);
    this.api.repositories(this.appCode()).subscribe({
      next: (repositories) => {
        this.repositories.set(repositories);
        this.loading.set(false);
        this.refreshScans();
      },
      error: (problem) => {
        this.loading.set(false);
        this.fail(problem);
      },
    });
  }

  /** Reads recent scans of every repository; keeps polling while any scan is still running. */
  private refreshScans(): void {
    this.stopPolling();
    const repositories = this.active();
    if (repositories.length === 0) {
      return;
    }
    forkJoin(repositories.map((r) => this.api.scans(r.id))).subscribe({
      next: (pages) => {
        const wasScanning = repositories.some((r) => this.isScanning(r.id));
        const byRepository: Record<number, Scan[]> = {};
        repositories.forEach((r, index) => (byRepository[r.id] = pages[index].content));
        this.scans.set(byRepository);
        if (repositories.some((r) => this.isScanning(r.id))) {
          this.timer = setTimeout(() => this.refreshScans(), POLL_MS);
        } else if (wasScanning) {
          this.notice.set('Scan finished. The dashboard now reflects the new history.');
          this.api.repositories(this.appCode()).subscribe((fresh) => this.repositories.set(fresh));
          const open = this.openComponents();
          if (open !== null) {
            this.loadComponents(open);
          }
        }
      },
      error: (problem) => this.fail(problem),
    });
  }

  private loadComponents(repositoryId: number): void {
    this.api.components(repositoryId).subscribe({
      next: (components) => this.components.set(components),
      error: (problem) => this.fail(problem),
    });
  }

  private stopPolling(): void {
    if (this.timer !== null) {
      clearTimeout(this.timer);
      this.timer = null;
    }
  }

  private fail(problem: unknown): void {
    this.busy.set(false);
    this.error.set(problemMessage(problem));
  }
}
