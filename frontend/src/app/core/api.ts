import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  Application,
  ComponentArea,
  GitHost,
  Page,
  Repository,
  Rule,
  RulePreview,
  Scan,
  Showcase,
  WindowChoice,
} from './models';

type Query = Record<string, string | number | boolean | null | undefined>;

/**
 * The only place that knows the REST API's URLs. The browser only ever talks to the application
 * itself; it is the application that fetches a repository registered by its link.
 */
@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1';

  applications(search: string, page: number, size: number): Observable<Page<Application>> {
    return this.http.get<Page<Application>>(`${this.base}/applications`, {
      params: params({ search: search || null, page, size }),
    });
  }

  registerApplication(body: Partial<Application>): Observable<Application> {
    return this.http.post<Application>(`${this.base}/applications`, body);
  }

  /** Deletes an application with its repositories and everything scanned for them. */
  deleteApplication(appCode: string): Observable<void> {
    return this.http.delete<void>(this.app(appCode));
  }

  repositories(appCode: string): Observable<Repository[]> {
    return this.http.get<Repository[]>(`${this.app(appCode)}/repositories`);
  }

  registerRepository(appCode: string, body: Partial<Repository>): Observable<Repository> {
    return this.http.post<Repository>(`${this.app(appCode)}/repositories`, body);
  }

  /** Removes a repository from its application; its scanned history is kept. */
  removeRepository(repositoryId: number): Observable<Repository> {
    return this.http.delete<Repository>(`${this.base}/repositories/${repositoryId}`);
  }

  /** Adds a removed repository back to its application. */
  restoreRepository(repositoryId: number): Observable<Repository> {
    return this.http.post<Repository>(`${this.base}/repositories/${repositoryId}/restore`, {});
  }

  /** The hosts a repository may be fetched from by its link. */
  gitHosts(): Observable<GitHost[]> {
    return this.http.get<GitHost[]>(`${this.base}/git-hosts`);
  }

  /**
   * Opens the host's own sign-on window on this computer. Answers once the user has finished
   * there, which can take minutes.
   */
  signInThroughWindow(host: string): Observable<GitHost> {
    return this.http.post<GitHost>(`${this.base}/git-hosts/${encodeURIComponent(host)}/sign-in/window`, null);
  }

  /** Signs in to a host with a token. It is sent once and is never returned by the application. */
  signIn(host: string, token: string): Observable<GitHost> {
    return this.http.put<GitHost>(`${this.base}/git-hosts/${encodeURIComponent(host)}/sign-in`, { token });
  }

  signOut(host: string): Observable<GitHost> {
    return this.http.delete<GitHost>(`${this.base}/git-hosts/${encodeURIComponent(host)}/sign-in`);
  }

  startScan(repositoryId: number, scanType: 'FULL' | 'INCREMENTAL'): Observable<Scan> {
    return this.http.post<Scan>(`${this.base}/repositories/${repositoryId}/scans`, { scanType });
  }

  scans(repositoryId: number, size = 5): Observable<Page<Scan>> {
    return this.http.get<Page<Scan>>(`${this.base}/repositories/${repositoryId}/scans`, {
      params: params({ page: 0, size }),
    });
  }

  components(repositoryId: number): Observable<ComponentArea[]> {
    return this.http.get<ComponentArea[]>(`${this.base}/repositories/${repositoryId}/components`);
  }

  createComponent(repositoryId: number, name: string, path: string): Observable<ComponentArea> {
    return this.http.post<ComponentArea>(`${this.base}/repositories/${repositoryId}/components`, {
      name,
      path,
    });
  }

  updateComponent(component: ComponentArea): Observable<ComponentArea> {
    return this.http.put<ComponentArea>(`${this.base}/components/${component.id}`, {
      name: component.name,
      componentType: component.componentType,
      active: component.active,
      version: component.version,
    });
  }

  showcase(appCode: string, choice: WindowChoice, repositoryId: number | null): Observable<Showcase> {
    return this.http.get<Showcase>(`${this.app(appCode)}/showcase`, {
      params: params({ ...choice, repositoryId }),
    });
  }

  rules(): Observable<Rule[]> {
    return this.http.get<Rule[]>(`${this.base}/rules`);
  }

  saveRule(rule: Partial<Rule>): Observable<Rule> {
    return rule.id
      ? this.http.put<Rule>(`${this.base}/rules/${rule.id}`, rule)
      : this.http.post<Rule>(`${this.base}/rules`, rule);
  }

  deleteRule(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/rules/${id}`);
  }

  previewRule(message: string): Observable<RulePreview> {
    return this.http.post<RulePreview>(`${this.base}/rules/preview`, { message });
  }

  reclassify(): Observable<{ repositories: number; commitsClassified: number }> {
    return this.http.post<{ repositories: number; commitsClassified: number }>(
      `${this.base}/rules/reclassify`,
      {},
    );
  }

  private app(appCode: string): string {
    return `${this.base}/applications/${encodeURIComponent(appCode)}`;
  }
}

function params(query: Query): HttpParams {
  let result = new HttpParams();
  for (const [key, value] of Object.entries(query)) {
    if (value !== null && value !== undefined && value !== '') {
      result = result.set(key, String(value));
    }
  }
  return result;
}

/** The message of an API error (RFC 9457 problem detail), in words a user can act on. */
export function problemMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return 'ShipLens is not reachable. Check that the application is running.';
    }
    const problem = error.error as { detail?: string; errors?: { field: string; message: string }[] } | null;
    if (problem?.errors?.length) {
      return problem.errors.map((e) => `${e.field}: ${e.message}`).join('; ');
    }
    if (problem?.detail) {
      return problem.detail;
    }
    return `The request failed (${error.status}).`;
  }
  return 'Something went wrong.';
}
