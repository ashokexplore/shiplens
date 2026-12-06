import { Pipe, PipeTransform } from '@angular/core';
import { WindowChoice, WindowType } from './models';

/** BUG_FIX -> "Bug fix"; used for categories, event types, levels and factor names. */
@Pipe({ name: 'label' })
export class LabelPipe implements PipeTransform {
  transform(value: string | null | undefined): string {
    return label(value);
  }
}

export function label(value: string | null | undefined): string {
  if (!value) {
    return '';
  }
  const text = value.replace(/_/g, ' ').toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** The business theme each effort category belongs to; mirrors ValueTheme on the server. */
const THEME_TITLES: Record<string, string> = {
  FEATURE: 'New and improved features',
  SECURITY: 'Security and compliance',
  REFACTORING: 'Modernization',
  TECHNICAL_DEBT: 'Modernization',
  INFRASTRUCTURE: 'Modernization',
  PERFORMANCE: 'Speed and scale',
  BUG_FIX: 'Quality and reliability',
  TESTING: 'Quality and reliability',
  DOCUMENTATION: 'Documentation and knowledge',
  UNCATEGORIZED: 'Application enhancements',
};

export function themeTitle(category: string | null | undefined): string {
  return (category && THEME_TITLES[category]) || 'Application enhancements';
}

/** BUG_FIX -> "Quality and reliability". */
@Pipe({ name: 'theme' })
export class ThemePipe implements PipeTransform {
  transform(category: string | null | undefined): string {
    return themeTitle(category);
  }
}

export const WINDOW_OPTIONS: { value: WindowType; label: string }[] = [
  { value: 'LAST_30_DAYS', label: 'Last 30 days' },
  { value: 'LAST_60_DAYS', label: 'Last 60 days' },
  { value: 'LAST_90_DAYS', label: 'Last 90 days' },
  { value: 'LAST_180_DAYS', label: 'Last 180 days' },
  { value: 'LAST_365_DAYS', label: 'Last 365 days' },
  { value: 'CUSTOM', label: 'Custom dates' },
];

export const DEFAULT_WINDOW: WindowChoice = { window: 'LAST_90_DAYS' };

/** +12.5% / -3% / "new" when there is no baseline to compare with. */
export function signedPercent(value: number | null): string {
  if (value === null) {
    return 'new';
  }
  return `${value > 0 ? '+' : ''}${value}%`;
}

export function signed(value: number): string {
  return `${value > 0 ? '+' : ''}${value.toLocaleString()}`;
}
