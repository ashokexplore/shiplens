import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Theme } from './core/theme';

@Component({
  selector: 'app-root',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatButtonModule],
  template: `
    <a class="skip-link" href="#main" (click)="focusMain($event)">Skip to main content</a>
    <header class="top">
      <a class="brand" routerLink="/applications" aria-label="ShipLens home">Ship<span>Lens</span></a>
      <nav class="links" aria-label="Main">
        <a routerLink="/applications" routerLinkActive="active">Applications</a>
        <a routerLink="/admin/rules" routerLinkActive="active">Categorization rules</a>
      </nav>
      <span class="spacer"></span>
      <button mat-stroked-button type="button" (click)="theme.cycle()">Theme: {{ theme.mode() }}</button>
    </header>
    <main id="main" tabindex="-1">
      <router-outlet />
    </main>
  `,
  styles: `
    .top {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 24px;
      padding: 10px 16px;
      background: var(--mat-sys-surface-container);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .brand {
      font-size: 1.3rem;
      font-weight: 700;
      text-decoration: none;
      color: var(--mat-sys-on-surface);
    }
    .brand span {
      color: var(--mat-sys-primary);
    }
    .links {
      display: flex;
      flex-wrap: wrap;
      gap: 4px 16px;
    }
    .links a {
      text-decoration: none;
      color: var(--mat-sys-on-surface-variant);
      font-weight: 600;
      padding: 6px 4px;
      border-bottom: 2px solid transparent;
    }
    .links a.active {
      color: var(--mat-sys-primary);
      border-bottom-color: var(--mat-sys-primary);
    }
    main:focus {
      outline: none;
    }
  `,
})
export class App {
  protected readonly theme = inject(Theme);

  protected focusMain(event: Event): void {
    event.preventDefault();
    document.getElementById('main')?.focus();
  }
}
