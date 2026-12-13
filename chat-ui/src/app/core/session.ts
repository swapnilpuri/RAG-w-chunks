import { Injectable, signal } from '@angular/core';
import { environment } from '../../environments/environment';

export type Theme = 'light' | 'dark';

/**
 * Session state of the Studio shell (ADR-0010 §3, §7). The API key entered on WF-001 is kept in sessionStorage
 * only (never localStorage), so it ends with the browser tab. Without one, the build-time environment key (if any)
 * is used, as before. The theme and the selected knowledge base are preferences, also per tab.
 */
@Injectable({ providedIn: 'root' })
export class Session {
  static readonly API_KEY = 'rag.studio.apiKey';
  static readonly THEME = 'rag.studio.theme';
  static readonly KB = 'rag.studio.kb';

  readonly apiKey = signal<string>(Session.read(Session.API_KEY));
  readonly theme = signal<Theme>(Session.read(Session.THEME) === 'dark' ? 'dark' : 'light');
  /** The selected knowledge base; '' means every knowledge base the caller may read (the API default). */
  readonly knowledgeBase = signal<string>(Session.read(Session.KB));

  /** The key sent as X-API-Key: the signed-in key, else the configured one, else none. */
  effectiveKey(): string {
    return this.apiKey() || environment.apiKey || '';
  }

  /** Which sign-in method is active (WF-001 states it). */
  method(): 'session-key' | 'configured-key' | 'none' {
    return this.apiKey() ? 'session-key' : environment.apiKey ? 'configured-key' : 'none';
  }

  signIn(key: string): void {
    this.apiKey.set(key.trim());
    Session.write(Session.API_KEY, key.trim());
  }

  signOut(): void {
    this.apiKey.set('');
    Session.write(Session.API_KEY, '');
  }

  setTheme(theme: Theme): void {
    this.theme.set(theme);
    Session.write(Session.THEME, theme);
  }

  setKnowledgeBase(kb: string): void {
    this.knowledgeBase.set(kb);
    Session.write(Session.KB, kb);
  }

  /** knowledgeBaseIds for a request body: omitted when every readable knowledge base is selected. */
  scope(): { knowledgeBaseIds?: string[] } {
    return this.knowledgeBase() ? { knowledgeBaseIds: [this.knowledgeBase()] } : {};
  }

  private static read(key: string): string {
    try {
      return globalThis.sessionStorage?.getItem(key) ?? '';
    } catch {
      return '';
    }
  }

  private static write(key: string, value: string): void {
    try {
      if (value) {
        globalThis.sessionStorage?.setItem(key, value);
      } else {
        globalThis.sessionStorage?.removeItem(key);
      }
    } catch {
      /* storage unavailable: the value lasts for this page only */
    }
  }
}
