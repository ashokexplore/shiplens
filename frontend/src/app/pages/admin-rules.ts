import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { Api, problemMessage } from '../core/api';
import { LabelPipe, label } from '../core/format';
import { EFFORT_CATEGORIES, Rule, RulePreview } from '../core/models';

interface RuleDraft {
  id: number | null;
  name: string;
  category: string;
  keywords: string;
  matchTarget: 'COMMIT_MESSAGE' | 'FILE_PATH';
  priority: number;
  enabled: boolean;
  version: number | null;
}

/** Administration of the keyword rules that categorize commits (FR4). */
@Component({
  selector: 'riq-admin-rules',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    LabelPipe,
  ],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>Categorization rules</h1>
          <p class="muted">
            Rules are tried in priority order, lowest number first; the first rule with a matching keyword
            decides a commit's category.
          </p>
        </div>
        <button mat-flat-button type="button" (click)="edit(null)">New rule</button>
      </div>

      @if (error()) {
        <div class="error-box" role="alert">{{ error() }}</div>
      }
      @if (notice()) {
        <p class="panel notice" role="status">{{ notice() }}</p>
      }
      @if (loading()) {
        <mat-progress-bar mode="indeterminate" aria-label="Working" />
      }

      @if (draft(); as d) {
        <form class="panel form" (ngSubmit)="save()" #form="ngForm" aria-label="Rule">
          <h2>{{ d.id ? 'Edit rule' : 'New rule' }}</h2>
          <div class="row">
            <mat-form-field>
              <mat-label>Name</mat-label>
              <input matInput name="name" [(ngModel)]="d.name" required maxlength="200" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>Category</mat-label>
              <mat-select name="category" [(ngModel)]="d.category" required>
                @for (category of categories; track category) {
                  <mat-option [value]="category">{{ category | label }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>Matches against</mat-label>
              <mat-select name="matchTarget" [(ngModel)]="d.matchTarget">
                <mat-option value="COMMIT_MESSAGE">Commit message</mat-option>
                <mat-option value="FILE_PATH">Changed file paths</mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field class="narrow">
              <mat-label>Priority</mat-label>
              <input matInput type="number" name="priority" [(ngModel)]="d.priority" required min="1" max="100000" />
            </mat-form-field>
          </div>
          <mat-form-field class="full">
            <mat-label>Keywords</mat-label>
            <input matInput name="keywords" [(ngModel)]="d.keywords" required />
            <mat-hint>Separate with commas. Whole words only: "fix" also matches fixes and fixed, not prefix.</mat-hint>
          </mat-form-field>
          <div class="row actions">
            <mat-checkbox name="enabled" [(ngModel)]="d.enabled">Enabled</mat-checkbox>
            <span class="spacer"></span>
            <button mat-button type="button" (click)="draft.set(null)">Cancel</button>
            <button mat-flat-button type="submit" [disabled]="form.invalid || loading()">Save</button>
          </div>
        </form>
      }

      <div class="panel table-scroll">
        <table class="data">
          <caption>
            {{ rules().length }} rules, in evaluation order
          </caption>
          <thead>
            <tr>
              <th scope="col" class="num">Priority</th>
              <th scope="col">Name</th>
              <th scope="col">Category</th>
              <th scope="col">Keywords</th>
              <th scope="col">Matches</th>
              <th scope="col">Status</th>
              <th scope="col"><span class="hidden">Actions</span></th>
            </tr>
          </thead>
          <tbody>
            @for (rule of rules(); track rule.id) {
              <tr>
                <td class="num">{{ rule.priority }}</td>
                <th scope="row">{{ rule.name }}</th>
                <td>{{ rule.category | label }}</td>
                <td>{{ rule.keywords.join(', ') }}</td>
                <td>{{ rule.matchTarget | label }}</td>
                <td>{{ rule.enabled ? 'Enabled' : 'Disabled' }}</td>
                <td class="nowrap">
                  <button mat-button type="button" (click)="edit(rule)">Edit</button>
                  @if (!rule.systemDefault) {
                    <button mat-button type="button" (click)="remove(rule)">Delete</button>
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>

      <div class="grid tools">
        <section class="panel span-6" aria-labelledby="preview-title">
          <h2 id="preview-title">Try a commit message</h2>
          <form class="row" (ngSubmit)="preview()">
            <mat-form-field class="grow" subscriptSizing="dynamic">
              <mat-label>Commit message</mat-label>
              <input matInput name="message" [(ngModel)]="message" maxlength="10000" />
            </mat-form-field>
            <button mat-stroked-button type="submit" [disabled]="!message.trim()">Check</button>
          </form>
          @if (previewResult(); as result) {
            <p class="result" role="status">
              Category: <strong>{{ result.category | label }}</strong>
              @if (result.ruleName) {
                — rule "{{ result.ruleName }}", keyword "{{ result.matchedKeyword }}"
              } @else {
                — no rule matched
              }
            </p>
          }
        </section>

        <section class="panel span-6" aria-labelledby="reclassify-title">
          <h2 id="reclassify-title">Apply rules to scanned history</h2>
          <p class="muted">
            Rule changes apply to commits scanned from now on. Re-classify to apply the current rules to every
            commit already scanned.
          </p>
          @if (confirming()) {
            <div class="row">
              <span>Re-classify all scanned commits?</span>
              <button mat-flat-button type="button" (click)="reclassify()">Yes, re-classify</button>
              <button mat-button type="button" (click)="confirming.set(false)">Cancel</button>
            </div>
          } @else {
            <button mat-stroked-button type="button" [disabled]="loading()" (click)="confirming.set(true)">
              Re-classify all commits
            </button>
          }
        </section>
      </div>
    </div>
  `,
  styles: `
    .form,
    .notice {
      margin-bottom: 16px;
    }
    .full {
      width: 100%;
    }
    .narrow {
      width: 120px;
    }
    .grow {
      flex: 1 1 240px;
    }
    .actions {
      margin-top: 12px;
    }
    .tools {
      margin-top: 16px;
    }
    .result {
      margin-top: 12px;
    }
    .nowrap {
      white-space: nowrap;
    }
    .hidden {
      position: absolute;
      left: -9999px;
    }
  `,
})
export class AdminRulesPage {
  private readonly api = inject(Api);

  protected readonly categories = EFFORT_CATEGORIES.filter((c) => c !== 'UNCATEGORIZED');
  protected readonly rules = signal<Rule[]>([]);
  protected readonly draft = signal<RuleDraft | null>(null);
  protected readonly previewResult = signal<RulePreview | null>(null);
  protected readonly loading = signal(false);
  protected readonly confirming = signal(false);
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected message = '';

  constructor() {
    this.load();
  }

  protected edit(rule: Rule | null): void {
    this.error.set('');
    this.draft.set(
      rule
        ? { ...rule, keywords: rule.keywords.join(', ') }
        : {
            id: null,
            name: '',
            category: 'FEATURE',
            keywords: '',
            matchTarget: 'COMMIT_MESSAGE',
            priority: 100,
            enabled: true,
            version: null,
          },
    );
  }

  protected save(): void {
    const draft = this.draft();
    if (!draft) {
      return;
    }
    this.run(
      this.api.saveRule({
        ...draft,
        id: draft.id ?? undefined,
        version: draft.version ?? undefined,
        keywords: draft.keywords.split(',').map((k) => k.trim()).filter((k) => k.length > 0),
      }),
      (saved) => {
        this.draft.set(null);
        this.notice.set(`Saved rule "${saved.name}". Re-classify to apply it to commits already scanned.`);
        this.load();
      },
    );
  }

  protected remove(rule: Rule): void {
    this.run(this.api.deleteRule(rule.id), () => {
      this.notice.set(`Deleted rule "${rule.name}".`);
      this.load();
    });
  }

  protected preview(): void {
    this.run(this.api.previewRule(this.message), (result) => this.previewResult.set(result));
  }

  protected reclassify(): void {
    this.confirming.set(false);
    this.run(this.api.reclassify(), (result) =>
      this.notice.set(
        `Re-classified ${result.commitsClassified.toLocaleString()} commits in ${result.repositories} ` +
          `${result.repositories === 1 ? 'repository' : 'repositories'}.`,
      ),
    );
  }

  private load(): void {
    this.run(this.api.rules(), (rules) => this.rules.set(rules));
  }

  private run<T>(request: import('rxjs').Observable<T>, done: (value: T) => void): void {
    this.loading.set(true);
    this.error.set('');
    request.subscribe({
      next: (value) => {
        this.loading.set(false);
        done(value);
      },
      error: (problem) => {
        this.loading.set(false);
        this.error.set(problemMessage(problem));
      },
    });
  }

  protected readonly label = label;
}
