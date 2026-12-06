import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { Api, problemMessage } from '../core/api';
import { DEFAULT_WINDOW } from '../core/format';
import { Showcase, WindowChoice } from '../core/models';
import { WindowPicker } from '../shared/window-picker';

/**
 * The executive dashboard for one application (FR10), as a delivery showcase. Its centre is the
 * list of deployments: every change merged into the main branch, what it changed (in the words of
 * its merge description and commits) and what that kind of work is for. Tags are shown where they
 * exist and are never required. Every figure comes from Git history; the business-value wording
 * is fixed per theme.
 */
@Component({
  selector: 'riq-dashboard',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe,
    DecimalPipe,
    FormsModule,
    RouterLink,
    MatFormFieldModule,
    MatProgressBarModule,
    MatSelectModule,
    WindowPicker,
  ],
  template: `
    <div class="page">
      <div class="page-head">
        <div>
          <h1>{{ data()?.name || appCode() }}</h1>
          <p class="muted">
            Application ID {{ appCode() }}
            @if (data()?.businessArea) {
              · {{ data()?.businessArea }}
            }
          </p>
        </div>
        <div class="row">
          @if (repositoryOptions().length > 1) {
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>Repository</mat-label>
              <mat-select [ngModel]="repositoryId()" (ngModelChange)="repositoryId.set($event)">
                <mat-option [value]="null">All repositories</mat-option>
                @for (repository of repositoryOptions(); track repository.id) {
                  <mat-option [value]="repository.id">{{ repository.name }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <riq-window-picker [initial]="choice()" (changed)="choice.set($event)" />
        </div>
      </div>

      @if (loading()) {
        <mat-progress-bar mode="indeterminate" aria-label="Loading dashboard" />
      }
      @if (error()) {
        <div class="error-box" role="alert">{{ error() }}</div>
      }

      @if (data(); as d) {
        @if (d.repositories.length === 0) {
          <div class="panel empty">
            This application has no repositories yet.
            <a [routerLink]="['/applications', appCode(), 'repositories']">Register a repository</a> and scan it
            to see what the team has delivered.
          </div>
        } @else {
          <section class="panel hero" aria-labelledby="hero-title">
            <p class="muted kicker">
              Delivery highlights · {{ d.window.start | date: 'd MMM y' }} – {{ d.window.end | date: 'd MMM y' }}
            </p>
            <h2 id="hero-title" class="headline">{{ headline() }}</h2>
            <dl class="figures">
              <div>
                <dd>{{ d.totals.changes | number }}</dd>
                <dt>{{ d.totals.changes === 1 ? 'Deployment' : 'Deployments' }}</dt>
              </div>
              @if (mix().total > d.totals.changes && d.totals.changes === d.deployments.length) {
                <div>
                  <dd>{{ mix().total | number }}</dd>
                  <dt>Features and capabilities delivered</dt>
                </div>
              }
              <div>
                <dd>{{ d.totals.contributors | number }}</dd>
                <dt>{{ d.totals.contributors === 1 ? 'Engineer contributing' : 'Engineers contributing' }}</dt>
              </div>
              <div>
                <dd>{{ d.totals.linesChanged | number }}</dd>
                <dt>Lines of code written or improved</dt>
              </div>
              @if (d.totals.releases > 0) {
                <div>
                  <dd>{{ d.totals.releases | number }}</dd>
                  <dt>{{ d.totals.releases === 1 ? 'Tagged release' : 'Tagged releases' }}</dt>
                </div>
              }
            </dl>
          </section>

          @if (d.deployments.length) {
            <section class="section" aria-labelledby="glance-title">
              <h2 id="glance-title">Delivery at a glance</h2>
              <p class="muted intro">
                @if (d.totals.changes > d.deployments.length) {
                  Based on the latest {{ d.deployments.length | number }} deployments in this period.
                } @else {
                  Every deployment in this period, counted from Git history.
                }
              </p>
              <div class="panel glance-box">
              <div class="grid">
                <figure class="span-6 chart">
                  <figcaption>
                    <h3>Deployments over time</h3>
                    <p class="muted count">Deployments each {{ timeline().unit }}</p>
                  </figcaption>
                  <div class="columns" role="img" [attr.aria-label]="timeline().summary">
                    @for (bar of timeline().bars; track $index) {
                      <div class="column" [attr.title]="bar.tip">
                        <span class="value">{{ bar.count ? bar.count : '' }}</span>
                        <span class="bar" [class.none]="!bar.count" [style.height.px]="bar.height"></span>
                        <span class="label muted">{{ bar.label }}</span>
                      </div>
                    }
                  </div>
                </figure>
                <figure class="span-6 chart">
                  <figcaption>
                    <h3>Features and capabilities by kind of work</h3>
                    <p class="muted count">
                      {{ mix().total | number }}
                      {{ mix().total === 1 ? 'feature or capability' : 'features and capabilities' }} delivered
                    </p>
                  </figcaption>
                  <table class="bars">
                    <tbody>
                      @for (row of mix().rows; track row.key) {
                        <tr [class]="'theme-' + row.key" [attr.title]="row.tip">
                          <th scope="row">{{ row.title }}</th>
                          <td class="track"><span class="bar" [style.width.%]="row.share"></span></td>
                          <td class="num">{{ row.count | number }}</td>
                          <td class="num muted">{{ row.percentage | number: '1.0-0' }}%</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </figure>
              </div>
              <div class="table-scroll each">
                <table class="data glance">
                  <thead>
                    <tr>
                      <th scope="col">Deployed</th>
                      <th scope="col">Change</th>
                      <th scope="col">Summary of the change</th>
                      <th scope="col">Benefit to the business</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (row of glance(); track row.id) {
                      <tr>
                        <td class="date">{{ row.deployedAt | date: 'd MMM y' }}</td>
                        <th scope="row">
                          <button type="button" class="jump" (click)="open(row.id)">{{ row.title }}</button>
                        </th>
                        <td>{{ row.summary }}</td>
                        <td>{{ row.benefit }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
              </div>
            </section>

            <section class="section" aria-labelledby="deployments-title">
              <h2 id="deployments-title">What we deployed</h2>
              <p class="muted intro">
                The details of each deployment: what it changed and how it helps the business, newest first.
              </p>
              @for (deployment of shownDeployments(); track deployment.id) {
                <article
                  class="panel deployment"
                  [class]="'theme-' + deployment.groups[0].key"
                  [id]="'deployment-' + deployment.id"
                  tabindex="-1"
                >
                  <header class="row">
                    <div>
                      <p class="muted when">
                        Deployed {{ deployment.deployedAt | date: 'd MMM y' }}
                        @if (d.repositories.length > 1) {
                          · {{ deployment.repositoryName }}
                        }
                        @if (deployment.areas.length) {
                          · in {{ deployment.areas.join(', ') }}
                        }
                      </p>
                      <h3>{{ deployment.title }}</h3>
                    </div>
                    <span class="spacer"></span>
                    <span class="chip kind"><span class="dot" aria-hidden="true"></span>{{ deployment.groups[0].title }}</span>
                    @for (tag of deployment.tags; track tag) {
                      <span class="chip">Tag {{ tag }}</span>
                    }
                    @if (deployment.release && !deployment.tags.includes(deployment.release)) {
                      <span class="chip">Released in {{ deployment.release }}</span>
                    }
                  </header>
                  @if (deployment.count > 1) {
                    <div class="mix">
                      <p class="total">
                        <strong>{{ deployment.count | number }}</strong> features and capabilities in this deployment
                      </p>
                      <div class="stack" aria-hidden="true">
                        @for (group of deployment.mix; track group.key) {
                          <span [class]="'theme-' + group.key" [style.flex-grow]="group.total"></span>
                        }
                      </div>
                      <ul class="legend">
                        @for (group of deployment.mix; track group.key) {
                          <li [class]="'theme-' + group.key">
                            <span class="dot" aria-hidden="true"></span>{{ group.title }}
                            <strong>{{ group.total | number }}</strong>
                          </li>
                        }
                      </ul>
                    </div>
                  }
                  @for (group of deployment.groups; track group.key) {
                    @if (group.changes.length || deployment.groups.length === 1) {
                      <div class="detail" [class]="'theme-' + group.key">
                        <div>
                          <h4><span class="dot" aria-hidden="true"></span>What changed · {{ group.title }}</h4>
                          <ul>
                            @for (item of group.changes; track item) {
                              <li>{{ item }}</li>
                            }
                          </ul>
                        </div>
                        <div>
                          <h4>How it helps the business</h4>
                          <p class="benefit">{{ group.benefit }}</p>
                        </div>
                      </div>
                    }
                  }
                </article>
              }
              @if (d.deployments.length > shownDeployments().length) {
                <button type="button" class="more" (click)="showAll.set(true)">
                  Show all {{ d.deployments.length | number }} deployments
                </button>
              }
              @if (showAll() && d.totals.changes > d.deployments.length) {
                <p class="muted">
                  Showing the latest {{ d.deployments.length | number }} of {{ d.totals.changes | number }}
                  deployments. Choose a shorter period to see earlier ones in detail.
                </p>
              }
            </section>
          }

          @if (d.themes.length) {
            <section class="section" aria-labelledby="themes-title">
              <h2 id="themes-title">Where the team invested its effort</h2>
              <p class="muted intro">Share of the deployments in this period, by the value they bring.</p>
              <div class="stack tall" aria-hidden="true">
                @for (theme of d.themes; track theme.key) {
                  <span [class]="'theme-' + theme.key" [style.width.%]="theme.percentage"></span>
                }
              </div>
              <div class="grid cards">
                @for (theme of d.themes; track theme.key) {
                  <article class="panel span-4 theme" [class]="'theme-' + theme.key">
                    <p class="share">{{ theme.percentage | number: '1.0-0' }}%</p>
                    <h3>{{ theme.title }}</h3>
                    <p class="muted count">{{ theme.changes | number }} {{ theme.changes === 1 ? 'deployment' : 'deployments' }}</p>
                    <p class="benefit">{{ theme.benefit }}</p>
                    @if (theme.highlights.length) {
                      <h4>Recently delivered</h4>
                      <ul>
                        @for (item of theme.highlights; track item) {
                          <li>{{ item }}</li>
                        }
                      </ul>
                    }
                  </article>
                }
              </div>
            </section>
          }

          @if (d.releases.length) {
            <section class="section" aria-labelledby="releases-title">
              <h2 id="releases-title">Tagged releases</h2>
              <p class="muted intro">Each release tag, the deployments it gathered and the value they carried.</p>
              <div class="grid">
                @for (release of d.releases; track release.repositoryId + release.tagName) {
                  <article class="panel span-6 release">
                    <header class="row">
                      <h3>{{ release.tagName }}</h3>
                      <span class="spacer"></span>
                      <span class="muted">
                        {{ release.releasedAt | date: 'd MMM y' }}
                        @if (d.repositories.length > 1) {
                          · {{ release.repositoryName }}
                        }
                      </span>
                    </header>
                    <p class="muted count">
                      {{ release.changes | number }} {{ release.changes === 1 ? 'deployment' : 'deployments' }} by
                      {{ release.contributors | number }}
                      {{ release.contributors === 1 ? 'engineer' : 'engineers' }} ·
                      {{ release.linesChanged | number }} lines of code
                    </p>
                    @if (release.themes.length) {
                      <div class="stack" aria-hidden="true">
                        @for (theme of release.themes; track theme.key) {
                          <span [class]="'theme-' + theme.key" [style.width.%]="theme.percentage"></span>
                        }
                      </div>
                      <table class="data effort">
                        <caption class="muted">
                          Share of effort in this release
                        </caption>
                        <tbody>
                          @for (theme of release.themes; track theme.key) {
                            <tr [class]="'theme-' + theme.key">
                              <th scope="row"><span class="dot" aria-hidden="true"></span>{{ theme.title }}</th>
                              <td class="num">{{ theme.percentage | number: '1.0-0' }}%</td>
                            </tr>
                          }
                        </tbody>
                      </table>
                    }
                    @if (release.highlights.length) {
                      <h4>Highlights</h4>
                      <ul>
                        @for (item of release.highlights; track item) {
                          <li>{{ item }}</li>
                        }
                      </ul>
                    }
                  </article>
                }
              </div>
            </section>
          }

          <section class="section" aria-labelledby="repositories-title">
            <h2 id="repositories-title">Our repositories</h2>
            <div class="panel table-scroll">
              <table class="data">
                <caption class="muted">
                  The full history behind this application ·
                  <a [routerLink]="['/applications', appCode(), 'repositories']">Manage repositories</a>
                </caption>
                <thead>
                  <tr>
                    <th scope="col">Repository</th>
                    <th scope="col">Branch</th>
                    <th scope="col" class="num">Deployments</th>
                    <th scope="col" class="num">Engineers</th>
                    <th scope="col" class="num">Tagged releases</th>
                    <th scope="col">Building since</th>
                    <th scope="col">Last scanned</th>
                  </tr>
                </thead>
                <tbody>
                  @for (repository of d.repositories; track repository.id) {
                    <tr>
                      <th scope="row">{{ repository.name }}</th>
                      <td>{{ repository.branchName }}</td>
                      <td class="num">{{ repository.changes | number }}</td>
                      <td class="num">{{ repository.contributors | number }}</td>
                      <td class="num">{{ repository.releases | number }}</td>
                      <td>{{ repository.firstCommitAt ? (repository.firstCommitAt | date: 'MMM y') : '—' }}</td>
                      <td>{{ repository.lastScannedAt ? (repository.lastScannedAt | date: 'd MMM y, HH:mm') : 'Not yet' }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>

          <p class="muted source">
            Generated by ShipLens rules from Git history; no AI was used. A deployment is a change merged into
            the main branch: a merged branch or pull request counts once, however many commits it took. What
            changed lists each commit message it brought in once, under its kind of work; how it helps names
            those changes and says what that kind of work is for. The charts count deployments by the date
            they reached main, and features and capabilities (each distinct commit message once) by their kind of work. Effort share is
            the share of deployments, each counted under the kind of work most of its listed changes are. Business value describes
            what each kind of work is for. Tags are shown where they exist; a tagged release gathers the
            deployments since the previous release tag.
          </p>
        }
      }
    </div>
  `,
  styles: `
    :host {
      /* Blue only: one hue stepped from strongest (business functionality) to faintest
         (modernization), in the order the kinds of work are always listed. Shade never stands
         alone: every mark has its name and number beside it, in the same order. */
      --t-NEW_CAPABILITIES: light-dark(#0b2a5b, #d6e6fc);
      --t-OTHER: light-dark(#123f86, #a9c9f6);
      --t-SECURITY: light-dark(#1a56b0, #7dadf0);
      --t-PERFORMANCE: light-dark(#2a78d6, #5593e8);
      --t-QUALITY: light-dark(#5b9be6, #3378d2);
      --t-KNOWLEDGE: light-dark(#8fbbee, #265fa8);
      --t-MODERNIZATION: light-dark(#c0d9f6, #1c4780);
      --chart-blue: light-dark(#1a56b0, #5593e8);
    }
    .theme-NEW_CAPABILITIES { --theme: var(--t-NEW_CAPABILITIES); }
    .theme-SECURITY { --theme: var(--t-SECURITY); }
    .theme-MODERNIZATION { --theme: var(--t-MODERNIZATION); }
    .theme-PERFORMANCE { --theme: var(--t-PERFORMANCE); }
    .theme-QUALITY { --theme: var(--t-QUALITY); }
    .theme-KNOWLEDGE { --theme: var(--t-KNOWLEDGE); }
    .theme-OTHER { --theme: var(--t-OTHER); }

    /* Every panel shares one inset, so headings, text and charts line up down the page. */
    .panel {
      padding: 20px 24px;
    }
    .hero {
      border-left: 6px solid var(--mat-sys-primary);
    }
    .kicker {
      font-size: 0.85rem;
      margin: 0;
    }
    .headline {
      font-size: 1.6rem;
      line-height: 1.3;
      margin: 4px 0 20px;
    }
    .figures {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
      gap: 16px 24px;
      margin: 0;
    }
    .figures div {
      display: flex;
      flex-direction: column;
      padding-left: 16px;
      border-left: 2px solid var(--mat-sys-outline-variant);
    }
    .figures dd {
      margin: 0;
      font-size: 2.2rem;
      font-weight: 700;
      line-height: 1.15;
      color: var(--mat-sys-primary);
    }
    .figures dt {
      color: var(--mat-sys-on-surface-variant);
    }
    .section {
      margin-top: 28px;
    }
    .section > h2 {
      margin-bottom: 2px;
    }
    .intro {
      margin: 0 0 12px;
    }
    .stack {
      display: flex;
      gap: 2px;
      height: 10px;
      border-radius: 5px;
      overflow: hidden;
      margin: 8px 0;
    }
    .stack.tall {
      height: 18px;
      border-radius: 9px;
      margin-bottom: 16px;
    }
    .stack span {
      background: var(--theme);
      min-width: 2px;
    }
    .theme {
      border-top: 5px solid var(--theme);
    }
    .share {
      font-size: 2.2rem;
      font-weight: 700;
      line-height: 1.1;
      margin: 0;
    }
    h3 {
      font-size: 1.1rem;
      margin: 2px 0;
    }
    h4 {
      font-size: 0.85rem;
      margin: 12px 0 4px;
      color: var(--mat-sys-on-surface-variant);
      text-transform: uppercase;
      letter-spacing: 0.04em;
    }
    .count {
      margin: 0 0 8px;
      font-size: 0.9rem;
    }
    .benefit {
      margin: 0;
      line-height: 1.5;
    }
    ul {
      margin: 0;
      padding-left: 18px;
      line-height: 1.6;
    }
    .deployment {
      border-left: 6px solid var(--theme);
      margin-bottom: 16px;
    }
    @media (max-width: 800px) {
      .detail {
        grid-template-columns: minmax(0, 1fr);
      }
    }

    .deployment header {
      align-items: flex-start;
      flex-wrap: wrap;
      gap: 6px 8px;
    }
    .deployment h3 {
      font-size: 1.25rem;
    }
    .when {
      margin: 0;
      font-size: 0.85rem;
    }
    .chip {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 999px;
      padding: 2px 10px;
      font-size: 0.8rem;
      white-space: nowrap;
    }
    .chip.kind {
      border-color: var(--theme);
      font-weight: 600;
    }
    .chip .dot {
      margin-right: 6px;
    }
    .glance-box .grid {
      gap: 16px 48px;
    }
    .each {
      margin-top: 24px;
      padding-top: 20px;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    .chart {
      margin: 0;
      display: flex;
      flex-direction: column;
    }
    .chart .columns,
    .chart .bars {
      margin-top: auto;
    }
    .chart figcaption {
      margin-bottom: 12px;
    }
    .columns {
      display: flex;
      align-items: flex-end;
      gap: 2px;
      margin-top: 12px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      padding-bottom: 22px;
      position: relative;
    }
    .column {
      flex: 1 1 0;
      min-width: 0;
      display: flex;
      flex-direction: column;
      align-items: center;
      position: relative;
    }
    .column .value {
      font-weight: 700;
      font-size: 0.95rem;
      line-height: 1.4;
      min-height: 1.4em;
    }
    .column .bar {
      width: min(70%, 44px);
      border-radius: 4px 4px 0 0;
      background: var(--chart-blue);
    }
    .column .bar.none {
      background: var(--mat-sys-outline-variant);
    }
    .column:hover .bar,
    .bars tr:hover .bar {
      filter: brightness(1.15);
    }
    .column .label {
      position: absolute;
      top: calc(100% + 4px);
      font-size: 0.72rem;
      white-space: nowrap;
    }
    .bars {
      width: 100%;
      border-collapse: collapse;
      margin-top: 12px;
    }
    .bars th {
      text-align: left;
      font-weight: 500;
      padding: 6px 12px 6px 0;
      width: 1%;
      white-space: nowrap;
    }
    .bars td {
      padding: 6px 0 6px 10px;
    }
    .bars .track {
      padding-left: 0;
      width: 100%;
    }
    .bars .bar {
      display: block;
      height: 16px;
      min-width: 3px;
      border-radius: 0 4px 4px 0;
      background: var(--theme);
    }
    .bars .num {
      text-align: right;
      font-weight: 700;
      white-space: nowrap;
      font-variant-numeric: tabular-nums;
    }
    .bars .num.muted {
      font-weight: 400;
    }
    .mix {
      margin: 10px 0 4px;
    }
    .mix .total {
      margin: 0;
      font-size: 0.9rem;
    }
    .mix .total strong {
      font-size: 1.3rem;
    }
    .mix .stack {
      height: 12px;
      border-radius: 6px;
      margin: 4px 0 6px;
    }
    /* Fixed columns, so the legends of all deployments line up under each other. */
    .legend {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
      gap: 2px 24px;
      list-style: none;
      padding: 0;
      font-size: 0.85rem;
    }
    @media (max-width: 700px) {
      .bars th {
        white-space: normal;
      }
    }
    .detail {
      display: grid;
      grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
      gap: 0 48px;
    }
    .detail + .detail {
      margin-top: 8px;
      padding-top: 4px;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    .glance th,
    .glance td {
      padding: 12px 16px 12px 0;
      line-height: 1.45;
    }
    .glance th[scope='row'] {
      white-space: normal;
      color: inherit;
      width: 26%;
    }
    .glance .date {
      white-space: nowrap;
      width: 1%;
    }
    .glance td:nth-child(3) {
      width: 30%;
    }
    .glance tbody tr:last-child th,
    .glance tbody tr:last-child td {
      border-bottom: 0;
    }
    .jump {
      font: inherit;
      font-weight: 600;
      text-align: left;
      padding: 0;
      border: 0;
      background: none;
      color: var(--mat-sys-primary);
      cursor: pointer;
    }
    .jump:hover,
    .jump:focus-visible {
      text-decoration: underline;
    }
    .deployment {
      scroll-margin-top: 16px;
    }
    .more {
      font: inherit;
      padding: 8px 16px;
      border-radius: 999px;
      border: 1px solid var(--mat-sys-outline);
      background: transparent;
      color: var(--mat-sys-primary);
      cursor: pointer;
    }
    .release h3 {
      font-size: 1.4rem;
    }
    .effort {
      margin-top: 4px;
    }
    .effort th {
      font-weight: 500;
    }
    .dot {
      display: inline-block;
      width: 10px;
      height: 10px;
      border-radius: 2px;
      margin-right: 8px;
      background: var(--theme);
    }
    .source {
      font-size: 0.85rem;
      margin-top: 24px;
    }
    @media (max-width: 1200px) and (min-width: 901px) {
      .cards .span-4 {
        grid-column: span 6;
      }
    }
  `,
})
export class DashboardPage {
  private readonly api = inject(Api);

  /** Bound from the route. */
  readonly appCode = input.required<string>();

  protected readonly choice = signal<WindowChoice>(DEFAULT_WINDOW);
  protected readonly repositoryId = signal<number | null>(null);
  protected readonly data = signal<Showcase | null>(null);
  /** Every repository of the application; the response lists only the selected one when filtered. */
  protected readonly repositoryOptions = signal<{ id: number; name: string }[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal('');

  /** Deployments listed before "Show all" is pressed. */
  private static readonly FIRST_DEPLOYMENTS = 8;
  protected readonly showAll = signal(false);
  protected readonly shownDeployments = computed(() => {
    const deployments = this.data()?.deployments ?? [];
    const shown = this.showAll() ? deployments : deployments.slice(0, DashboardPage.FIRST_DEPLOYMENTS);
    return shown.map((deployment) => {
      const mix = deployment.groups.filter((group) => group.total > 0);
      return { ...deployment, mix, count: mix.reduce((sum, group) => sum + group.total, 0) };
    });
  });

  /** Key changes quoted in one line of the quick-glance grid. */
  private static readonly GLANCE_KEYS = 3;
  /** Lines that stand for many commits and say nothing specific about the application. */
  private static readonly GENERIC = /^(Further |Container images rebuilt|Build and deployment pipeline)/;

  /**
   * One line per deployment: its key changes in their own words (the first of each kind of work,
   * business functionality first, leaving out the one its name already gives) and what its
   * largest kind of work is for, taken from the closing part of that theme's benefit sentence.
   */
  protected readonly glance = computed(() =>
    (this.data()?.deployments ?? []).map((deployment) => {
      const groups = deployment.groups.filter((group) => group.total > 0);
      const count = groups.reduce((sum, group) => sum + group.total, 0);
      // Largest kinds of work first; equal ones keep business functionality first.
      const lead = [...groups].sort((a, b) => b.total - a.total);
      // The name already quotes the leading change; do not say it twice.
      const named = (change: string) => deployment.title.startsWith(change.slice(0, 60));
      const lists = groups.map((group) =>
        group.changes.filter((change) => !DashboardPage.GENERIC.test(change) && !named(change)),
      );
      const keys: string[] = [];
      for (let turn = 0; keys.length < DashboardPage.GLANCE_KEYS && lists.some((list) => list.length > turn); turn++) {
        for (const list of lists) {
          if (list.length > turn && keys.length < DashboardPage.GLANCE_KEYS) {
            keys.push(list[turn]);
          }
        }
      }
      const inName = groups.some((group) => group.changes.some(named)) ? 1 : 0;
      const more = count - keys.length - inName;
      const generic = groups.flatMap((group) => group.changes).find((change) => !change.startsWith('Further '));
      // Very high level: only what the largest kind of work is for.
      const outcomes = lead
        .slice(0, 1)
        .map((group) => group.benefit.split('this deployment ')[1]?.replace(/\.$/, ''))
        .filter((outcome): outcome is string => !!outcome);
      const benefit = outcomes.join('; and ');
      return {
        id: deployment.id,
        deployedAt: deployment.deployedAt,
        title: deployment.title,
        summary: keys.length
          ? keys.join('; ') + (more > 0 ? `; and ${more.toLocaleString()} more` : '') + '.'
          : inName && more > 0
            ? `Delivered together with ${more.toLocaleString()} supporting ${more === 1 ? 'update' : 'updates'}.`
            : (inName ? lead[0].title : (generic ?? deployment.groups[0].title)) + '.',
        benefit: benefit ? benefit.charAt(0).toUpperCase() + benefit.slice(1) + '.' : deployment.groups[0].benefit,
      };
    }),
  );

  /** Shows a deployment's details, listing every deployment first when it is not among those shown. */
  protected open(id: number): void {
    if (!this.shownDeployments().some((deployment) => deployment.id === id)) {
      this.showAll.set(true);
    }
    setTimeout(() => {
      const card = document.getElementById('deployment-' + id);
      card?.scrollIntoView({ block: 'start' });
      card?.focus({ preventScroll: true });
    });
  }

  /** Tallest column of the deployments chart, in pixels. */
  private static readonly COLUMN_HEIGHT = 130;
  /** Periods up to this many days are charted by week, longer ones by month. */
  private static readonly WEEKLY_UP_TO_DAYS = 92;
  private static readonly DAY = 86_400_000;

  /** Deployments per week or month across the chosen period, empty weeks and months included. */
  protected readonly timeline = computed(() => {
    const d = this.data();
    if (!d) {
      return { unit: 'month', summary: '', bars: [] as { label: string; count: number; height: number; tip: string }[] };
    }
    const start = new Date(d.window.start);
    // Weeks and months run from midnight, so a deployment is counted under its own date.
    start.setHours(0, 0, 0, 0);
    const end = new Date(d.window.end);
    const weekly = (end.getTime() - start.getTime()) / DashboardPage.DAY <= DashboardPage.WEEKLY_UP_TO_DAYS;
    const buckets: { label: string; name: string; count: number }[] = [];
    let indexOf: (at: Date) => number;
    if (weekly) {
      const week = 7 * DashboardPage.DAY;
      const weeks = Math.max(1, Math.ceil((end.getTime() - start.getTime()) / week));
      for (let index = 0; index < weeks; index++) {
        const from = new Date(start.getTime() + index * week);
        const label = from.toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
        buckets.push({ label, name: `week of ${label}`, count: 0 });
      }
      indexOf = (at) => Math.min(weeks - 1, Math.floor((at.getTime() - start.getTime()) / week));
    } else {
      const first = start.getFullYear() * 12 + start.getMonth();
      const last = end.getFullYear() * 12 + end.getMonth();
      for (let month = first; month <= last; month++) {
        const from = new Date(Math.floor(month / 12), month % 12, 1);
        buckets.push({
          label: from.toLocaleDateString(undefined, { month: 'short' }),
          name: from.toLocaleDateString(undefined, { month: 'long', year: 'numeric' }),
          count: 0,
        });
      }
      indexOf = (at) => at.getFullYear() * 12 + at.getMonth() - first;
    }
    for (const deployment of d.deployments) {
      const bucket = buckets[indexOf(new Date(deployment.deployedAt))];
      if (bucket) {
        bucket.count++;
      }
    }
    const most = Math.max(1, ...buckets.map((bucket) => bucket.count));
    const unit = weekly ? 'week' : 'month';
    const busiest = buckets.reduce((best, bucket) => (bucket.count > best.count ? bucket : best), buckets[0]);
    return {
      unit,
      summary:
        `Deployments each ${unit}: ${d.deployments.length} in all` +
        (busiest?.count ? `, most in the ${busiest.name} (${busiest.count}).` : '.'),
      // Many columns: name every other one so the names never run into each other.
      bars: buckets.map((bucket, index) => ({
        label: buckets.length > 8 && index % 2 === 1 ? '' : bucket.label,
        count: bucket.count,
        height: bucket.count ? Math.max(4, (bucket.count / most) * DashboardPage.COLUMN_HEIGHT) : 2,
        tip: `${bucket.name}: ${bucket.count} ${bucket.count === 1 ? 'deployment' : 'deployments'}`,
      })),
    };
  });

  /** Business functionality first, modernization last: the order the deployments list uses. */
  private static readonly THEME_ORDER = [
    'NEW_CAPABILITIES',
    'OTHER',
    'SECURITY',
    'PERFORMANCE',
    'QUALITY',
    'KNOWLEDGE',
    'MODERNIZATION',
  ];

  /** The changes of every listed deployment, counted by kind of work. */
  protected readonly mix = computed(() => {
    const counts = new Map<string, { title: string; count: number }>();
    for (const deployment of this.data()?.deployments ?? []) {
      for (const group of deployment.groups) {
        const entry = counts.get(group.key) ?? { title: group.title, count: 0 };
        entry.count += group.total;
        counts.set(group.key, entry);
      }
    }
    const total = [...counts.values()].reduce((sum, entry) => sum + entry.count, 0);
    const most = Math.max(1, ...[...counts.values()].map((entry) => entry.count));
    const rows = DashboardPage.THEME_ORDER.filter((key) => (counts.get(key)?.count ?? 0) > 0).map((key) => {
      const { title, count } = counts.get(key)!;
      const percentage = (count / total) * 100;
      return {
        key,
        title,
        count,
        percentage,
        share: (count / most) * 100,
        tip: `${title}: ${count} of the features and capabilities delivered, ${Math.round(percentage)}%`,
      };
    });
    return { total, rows };
  });

  protected readonly headline = computed(() => {
    const d = this.data();
    if (!d) {
      return '';
    }
    const deployments = d.totals.changes;
    if (deployments === 0) {
      return 'Choose a longer period to see what the team has deployed.';
    }
    const delivered = `${deployments.toLocaleString()} ${deployments === 1 ? 'deployment' : 'deployments'}`;
    const lead = d.themes[0];
    const focus = lead
      ? `, with ${Math.round(lead.percentage)}% of the effort invested in ${lead.title.toLowerCase()}`
      : '';
    return `${d.name} made ${delivered} in this period${focus}.`;
  });

  constructor() {
    effect((onCleanup) => {
      const appCode = this.appCode();
      const choice = this.choice();
      const repositoryId = this.repositoryId();
      this.loading.set(true);
      this.error.set('');
      const request = this.api.showcase(appCode, choice, repositoryId).subscribe({
        next: (showcase) => {
          this.data.set(showcase);
          if (repositoryId === null) {
            this.repositoryOptions.set(showcase.repositories.map(({ id, name }) => ({ id, name })));
          }
          this.loading.set(false);
        },
        error: (problem) => {
          this.error.set(problemMessage(problem));
          this.loading.set(false);
        },
      });
      onCleanup(() => request.unsubscribe());
    });
  }
}
