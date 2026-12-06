import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'applications' },
  {
    path: 'applications',
    title: 'Applications — ShipLens',
    loadComponent: () => import('./pages/applications').then((m) => m.ApplicationsPage),
  },
  { path: 'applications/:appCode', pathMatch: 'full', redirectTo: 'applications/:appCode/dashboard' },
  {
    path: 'applications/:appCode/dashboard',
    title: 'Dashboard — ShipLens',
    loadComponent: () => import('./pages/dashboard').then((m) => m.DashboardPage),
  },
  {
    path: 'applications/:appCode/repositories',
    title: 'Repositories — ShipLens',
    loadComponent: () => import('./pages/repositories').then((m) => m.RepositoriesPage),
  },
  {
    path: 'admin/rules',
    title: 'Categorization rules — ShipLens',
    loadComponent: () => import('./pages/admin-rules').then((m) => m.AdminRulesPage),
  },
  { path: '**', redirectTo: 'applications' },
];
