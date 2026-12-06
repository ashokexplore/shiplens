// Shapes of the ShipLens REST API (/api/v1). Kept in one file so a change in the API is one edit.

export type WindowType =
  | 'LAST_30_DAYS'
  | 'LAST_60_DAYS'
  | 'LAST_90_DAYS'
  | 'LAST_180_DAYS'
  | 'LAST_365_DAYS'
  | 'CUSTOM';

export const EFFORT_CATEGORIES = [
  'FEATURE',
  'BUG_FIX',
  'SECURITY',
  'REFACTORING',
  'TECHNICAL_DEBT',
  'PERFORMANCE',
  'INFRASTRUCTURE',
  'DOCUMENTATION',
  'TESTING',
  'UNCATEGORIZED',
] as const;

/** What the user picked in the window selector. */
export interface WindowChoice {
  window: WindowType;
  from?: string;
  to?: string;
}

export interface WindowRange {
  type: WindowType;
  start: string;
  end: string;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface Application {
  id: number;
  appCode: string;
  name: string;
  businessArea: string | null;
  description: string | null;
  active: boolean;
  version: number;
}

export interface Repository {
  id: number;
  appCode: string;
  name: string;
  localPath: string;
  remoteUrl: string | null;
  /** Fetched from remoteUrl by ShipLens itself, rather than read from a folder the user cloned. */
  remote: boolean;
  branchName: string;
  active: boolean;
  lastScannedCommitSha: string | null;
  lastScannedAt: string | null;
  version: number;
}

/** A host repositories may be fetched from, and whether this browser session holds a sign-in for it. */
export interface GitHost {
  host: string;
  signedIn: boolean;
  /** Whether Sign in can open the host's sign-on window; false when ShipLens is not running on this computer. */
  windowAvailable: boolean;
}

export interface Scan {
  id: number;
  repositoryId: number;
  scanType: 'FULL' | 'INCREMENTAL';
  status: 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED';
  requestedAt: string;
  completedAt: string | null;
  commitsScanned: number;
  filesScanned: number;
  errorMessage: string | null;
}

export interface ThemeShare {
  key: string;
  title: string;
  benefit: string;
  /** Changes merged into the main branch. */
  changes: number;
  percentage: number;
  highlights: string[];
}

export interface ShowcaseRelease {
  tagName: string;
  repositoryId: number;
  repositoryName: string;
  releasedAt: string;
  changes: number;
  contributors: number;
  linesChanged: number;
  themes: ThemeShare[];
  highlights: string[];
}

/** One change merged into the main branch, with what it changed and what it is for. */
export interface ShowcaseDeployment {
  id: number;
  title: string;
  deployedAt: string;
  repositoryId: number;
  repositoryName: string;
  /** Tags placed on the deployment itself. */
  tags: string[];
  /** The release tag it first shipped under, when one was tagged after it. */
  release: string | null;
  /**
   * What it changed, by business theme (main theme first), each change once, with how those
   * changes help the business.
   */
  groups: { key: string; title: string; changes: string[]; benefit: string; total: number }[];
  areas: string[];
}

export interface ShowcaseRepository {
  id: number;
  name: string;
  branchName: string;
  lastScannedAt: string | null;
  changes: number;
  contributors: number;
  releases: number;
  firstCommitAt: string | null;
}

/** The delivery showcase behind the dashboard: what was delivered, by business theme and release. */
export interface Showcase {
  appCode: string;
  name: string;
  businessArea: string | null;
  repositoryId: number | null;
  window: WindowRange;
  totals: { releases: number; changes: number; contributors: number; linesChanged: number };
  /** Newest first; the latest 50 when there are more (totals.changes has the full count). */
  deployments: ShowcaseDeployment[];
  themes: ThemeShare[];
  releases: ShowcaseRelease[];
  repositories: ShowcaseRepository[];
}

export interface Rule {
  id: number;
  name: string;
  category: string;
  keywords: string[];
  matchTarget: 'COMMIT_MESSAGE' | 'FILE_PATH';
  priority: number;
  enabled: boolean;
  systemDefault: boolean;
  version: number;
}

export interface RulePreview {
  category: string;
  ruleName: string | null;
  matchedKeyword: string | null;
}

export interface ComponentArea {
  id: number;
  repositoryId: number;
  name: string;
  path: string;
  componentType: string;
  source: 'AUTO_DETECTED' | 'MANUAL';
  active: boolean;
  version: number;
}
