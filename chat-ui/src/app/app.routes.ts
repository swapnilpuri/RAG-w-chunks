import { Routes } from '@angular/router';
import { ChatPage } from './features/chat/chat-page';

/**
 * One route per implemented screen, /wf-0NN-<slug> (ADR-0010 §2). The chat stays at "/" and /wf-014-chat is the
 * same component. Every other screen is a lazily loaded standalone component.
 */
export const routes: Routes = [
  { path: '', component: ChatPage, title: 'RAG Chat Studio' },
  { path: 'wf-014-chat', component: ChatPage, title: 'RAG Chat Studio' },
  { path: 'wf-001-login', title: 'Sign in',
    loadComponent: () => import('./features/login/login-page').then(m => m.LoginPage) },
  { path: 'wf-012-playground', title: 'Retrieval Playground',
    loadComponent: () => import('./features/playground/playground-page').then(m => m.PlaygroundPage) },
  { path: 'wf-015-evidence', title: 'Retrieval & Evidence Inspector',
    loadComponent: () => import('./features/evidence/evidence-page').then(m => m.EvidencePage) },
  { path: 'wf-015-evidence/:traceId', title: 'Retrieval & Evidence Inspector',
    loadComponent: () => import('./features/evidence/evidence-page').then(m => m.EvidencePage) },
  { path: 'wf-023-registry', title: 'Model & Prompt Registry',
    loadComponent: () => import('./features/registry/registry-page').then(m => m.RegistryPage) },
  { path: 'wf-025-traces', title: 'Trace Explorer',
    loadComponent: () => import('./features/traces/traces-page').then(m => m.TracesPage) },
  { path: 'wf-026-observability', title: 'Observability Dashboard',
    loadComponent: () => import('./features/observability/observability-page').then(m => m.ObservabilityPage) },
  { path: 'wf-028-admin', title: 'Administration',
    loadComponent: () => import('./features/admin/admin-page').then(m => m.AdminPage) },
  { path: '**', redirectTo: '' },
];
