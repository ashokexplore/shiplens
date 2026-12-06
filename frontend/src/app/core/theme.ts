import { DOCUMENT } from '@angular/common';
import { Injectable, InjectionToken, inject, signal } from '@angular/core';

export type ThemeMode = 'system' | 'light' | 'dark';

export const THEME_STORAGE_KEY = new InjectionToken<string>('theme.storage.key', {
  providedIn: 'root',
  factory: () => 'shiplens.theme',
});

/** Light (the default), dark, or follow the operating system. The choice is remembered on this machine. */
@Injectable({ providedIn: 'root' })
export class Theme {
  private readonly key = inject(THEME_STORAGE_KEY);
  private readonly root = inject(DOCUMENT).documentElement;
  readonly mode = signal<ThemeMode>(this.stored());

  constructor() {
    this.apply(this.mode());
  }

  /** system -> light -> dark -> system */
  cycle(): void {
    const next: ThemeMode = this.mode() === 'system' ? 'light' : this.mode() === 'light' ? 'dark' : 'system';
    this.mode.set(next);
    this.apply(next);
    try {
      localStorage.setItem(this.key, next);
    } catch {
      // Storage may be unavailable; the choice then lasts for this visit only.
    }
  }

  private apply(mode: ThemeMode): void {
    this.root.classList.remove('light', 'dark');
    if (mode !== 'system') {
      this.root.classList.add(mode);
    }
  }

  private stored(): ThemeMode {
    try {
      const value = localStorage.getItem(this.key);
      return value === 'dark' || value === 'system' ? value : 'light';
    } catch {
      return 'light';
    }
  }
}
