import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiClient, ApiError } from '../../core/api-client';
import { Session } from '../../core/session';

/**
 * WF-001 Login (FR-ADM-001; ADR-0010 §7). The API-key sign-in the backend accepts today: the key is checked with
 * one authenticated read and kept in sessionStorage only, never localStorage. The OIDC Authorization Code + PKCE
 * flow is added when DR-G2-HD11B approves the identity-provider targets; until then this screen says so.
 */
@Component({
  selector: 'app-login-page',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="page">
      <div class="eyebrow">WF-001 · Home &amp; Access</div>
      <h1>Sign in</h1>
      <div class="card">
        <h2>Active method: {{ label() }}</h2>
        <p class="muted">The key is kept for this browser tab only (sessionStorage) and sent as the X-API-Key header.
          Registration is managed outside the Studio.</p>
        <form (ngSubmit)="signIn()">
          <label class="field">
            <span>API key</span>
            <input name="key" type="password" [(ngModel)]="key" autocomplete="off" required />
          </label>
          <div class="row">
            <button class="btn primary" type="submit" [disabled]="!key.trim() || busy()">Sign in</button>
            @if (session.apiKey()) { <button class="btn" type="button" (click)="signOut()">Sign out</button> }
          </div>
        </form>
        @if (message()) { <p class="banner" role="status">{{ message() }}</p> }
      </div>
      <p class="banner">Single sign-on (OIDC with PKCE) is not available yet: it waits for the owner's identity-provider
        decision (DR-G2-HD11B).</p>
    </main>
  `,
})
export class LoginPage {
  protected readonly session = inject(Session);
  private readonly api = inject(ApiClient);
  key = '';
  readonly busy = signal(false);
  readonly message = signal('');

  label(): string {
    return { 'session-key': 'API key (this tab)', 'configured-key': 'API key (configured for this build)', none: 'none' }
      [this.session.method()];
  }

  async signIn(): Promise<void> {
    const previous = this.session.apiKey();
    this.busy.set(true);
    this.session.signIn(this.key);
    try {
      await this.api.get('/api/rag/v1/strategies');
      this.message.set('Signed in.');
      this.key = '';
    } catch (e) {
      if (previous) this.session.signIn(previous); else this.session.signOut();
      this.message.set(e instanceof ApiError ? e.describe() : 'The key could not be checked.');
    } finally {
      this.busy.set(false);
    }
  }

  signOut(): void {
    this.session.signOut();
    this.message.set('Signed out.');
  }
}
