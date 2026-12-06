import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';

/** Section links for one application. The dashboard is the only section offered. */
@Component({
  selector: 'riq-app-nav',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, RouterLinkActive],
  template: `
    <nav class="tabs" [attr.aria-label]="'Sections for application ' + appCode()">
      @for (link of links; track link.path) {
        <a
          [routerLink]="['/applications', appCode(), link.path]"
          routerLinkActive="active"
          ariaCurrentWhenActive="page"
          >{{ link.label }}</a
        >
      }
    </nav>
  `,
  styles: `
    .tabs {
      display: flex;
      flex-wrap: wrap;
      gap: 4px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      margin-bottom: 20px;
    }
    a {
      padding: 10px 16px;
      text-decoration: none;
      color: var(--mat-sys-on-surface-variant);
      border-bottom: 3px solid transparent;
      font-weight: 600;
    }
    a.active {
      color: var(--mat-sys-primary);
      border-bottom-color: var(--mat-sys-primary);
    }
  `,
})
export class AppNav {
  readonly appCode = input.required<string>();

  protected readonly links = [
    { path: 'dashboard', label: 'Dashboard' },
  ];
}
