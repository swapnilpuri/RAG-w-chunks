import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiClient, ApiError } from '../../core/api-client';

export interface AuditItem {
  id: number;
  occurredAt: string;
  subject: string;
  action: string;
  target: string;
  outcome: string;
  correlationId?: string;
  traceId?: string;
}

/**
 * WF-028 Administration (FR-ADM-002..004; ADR-0007 §6): roles, knowledge-base grants, document ACLs and the audit
 * log, through the admin API. The server checks ADMIN on every call and audits each change, refusal and failure;
 * this screen adds nothing to that boundary. Provider policy and budgets are configuration in M3 (read-only here
 * when an API exists).
 */
@Component({
  selector: 'app-admin-page',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="page">
      <div class="eyebrow">WF-028 · Administration</div>
      <h1>Administration</h1>
      <p class="muted">Every change and every refused call is recorded in the audit log below. Changes apply to the next request.</p>
      @if (result()) { <p class="banner" role="status">{{ result() }}</p> }
      <div class="grid">
        <form class="card" (ngSubmit)="roles()">
          <h2>Principal roles</h2>
          <label class="field"><span>Subject (e.g. apikey:key-0123abcd)</span><input name="rs" [(ngModel)]="roleSubject" required /></label>
          <label class="field"><span>Role</span>
            <select name="role" [(ngModel)]="role"><option>KB_EDITOR</option><option>EVALUATOR</option><option>ADMIN</option></select></label>
          <div class="row">
            <button class="btn" type="submit" [disabled]="!roleSubject">Show roles</button>
            <button class="btn" type="button" (click)="change('PUT', rolePath())" [disabled]="!roleSubject">Grant</button>
            <button class="btn" type="button" (click)="change('DELETE', rolePath())" [disabled]="!roleSubject">Revoke</button>
          </div>
        </form>
        <form class="card" (ngSubmit)="change('PUT', kbPath())">
          <h2>Knowledge-base grants</h2>
          <label class="field"><span>Knowledge base id</span><input name="kb" [(ngModel)]="kbId" required /></label>
          <label class="field"><span>Subject</span><input name="ks" [(ngModel)]="kbSubject" required /></label>
          <label class="field"><span>Permission</span>
            <select name="perm" [(ngModel)]="permission"><option>READ</option><option>WRITE</option></select></label>
          <div class="row">
            <button class="btn" type="submit" [disabled]="!kbId || !kbSubject">Grant</button>
            <button class="btn" type="button" (click)="change('DELETE', kbPath())" [disabled]="!kbId || !kbSubject">Remove</button>
          </div>
        </form>
        <form class="card" (ngSubmit)="change('PUT', aclPath())">
          <h2>Document access</h2>
          <label class="field"><span>Document id</span><input name="doc" [(ngModel)]="documentId" required /></label>
          <label class="field"><span>Subject ("nobody" hides the document from everyone)</span><input name="ds" [(ngModel)]="docSubject" required /></label>
          <div class="row">
            <button class="btn" type="submit" [disabled]="!documentId || !docSubject">Restrict to subject</button>
            <button class="btn" type="button" (click)="change('DELETE', aclPath())" [disabled]="!documentId || !docSubject">Remove entry</button>
          </div>
        </form>
      </div>
      <section class="card">
        <div class="row" style="justify-content: space-between"><h2>Audit log</h2>
          <button type="button" class="btn" (click)="loadAudit()">Refresh</button></div>
        @if (error()) { <p class="banner error" role="alert">{{ error() }}</p> }
        <div class="tablewrap"><table>
          <caption class="sr-only">Audit events, newest first</caption>
          <thead><tr><th scope="col">When</th><th scope="col">Subject</th><th scope="col">Action</th><th scope="col">Target</th><th scope="col">Outcome</th><th scope="col">Reference</th></tr></thead>
          <tbody>
            @for (a of audit(); track a.id) {
              <tr><td>{{ a.occurredAt }}</td><td>{{ a.subject }}</td><td>{{ a.action }}</td><td>{{ a.target }}</td>
                <td><span class="tag" [class.good]="a.outcome === 'SUCCEEDED'" [class.bad]="a.outcome !== 'SUCCEEDED'">{{ a.outcome }}</span></td>
                <td>{{ a.correlationId }}</td></tr>
            } @empty { <tr><td colspan="6" class="muted">No audit events loaded.</td></tr> }
          </tbody>
        </table></div>
      </section>
    </main>
  `,
})
export class AdminPage implements OnInit {
  private readonly api = inject(ApiClient);
  readonly audit = signal<AuditItem[]>([]);
  readonly error = signal('');
  readonly result = signal('');
  roleSubject = '';
  role = 'KB_EDITOR';
  kbId = '';
  kbSubject = '';
  permission = 'READ';
  documentId = '';
  docSubject = '';

  ngOnInit(): void {
    void this.loadAudit();
  }

  rolePath(): string {
    return `/api/rag/v1/admin/principals/${enc(this.roleSubject)}/roles/${enc(this.role)}`;
  }

  kbPath(): string {
    return `/api/rag/v1/admin/knowledge-bases/${enc(this.kbId)}/grants/${enc(this.kbSubject)}/${enc(this.permission)}`;
  }

  aclPath(): string {
    return `/api/rag/v1/admin/documents/${enc(this.documentId)}/acl/${enc(this.docSubject)}`;
  }

  async loadAudit(): Promise<void> {
    this.error.set('');
    try {
      const r = await this.api.get<{ items: AuditItem[] }>('/api/rag/v1/admin/audit', { limit: 50 });
      this.audit.set(r.items ?? []);
    } catch (e) {
      this.audit.set([]);
      this.error.set(e instanceof ApiError ? e.describe() : 'The audit log could not be loaded.');
    }
  }

  async roles(): Promise<void> {
    try {
      const r = await this.api.get<{ subject: string; assignedRoles: string[]; effectiveRoles: string[] }>(
        `/api/rag/v1/admin/principals/${enc(this.roleSubject)}/roles`);
      this.result.set(`${r.subject}: assigned ${r.assignedRoles.join(', ') || 'none'}; effective ${r.effectiveRoles.join(', ')}.`);
    } catch (e) {
      this.result.set(e instanceof ApiError ? e.describe() : 'The roles could not be read.');
    }
    void this.loadAudit();
  }

  async change(method: 'PUT' | 'DELETE', path: string): Promise<void> {
    try {
      const r = method === 'PUT'
        ? await this.api.put<{ action: string; target: string; changed: boolean }>(path)
        : await this.api.delete<{ action: string; target: string; changed: boolean }>(path);
      this.result.set(`${r.action} ${r.target}: ${r.changed ? 'changed' : 'already in that state'}.`);
    } catch (e) {
      this.result.set(e instanceof ApiError ? e.describe() : 'The change failed.');
    }
    void this.loadAudit();
  }
}

function enc(v: string): string {
  return encodeURIComponent(v.trim());
}
