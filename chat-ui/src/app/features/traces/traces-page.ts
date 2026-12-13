import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiClient, ApiError } from '../../core/api-client';

export interface TraceSummary {
  traceId: string;
  endpoint: string;
  status: string;
  errorCode?: string | null;
  startedAt: string;
  durationMs: number;
}

/**
 * WF-025 Trace Explorer (FR-OBS-011, FR-OBS-013, FR-CHAT-009): the caller's own execution traces, newest first,
 * each opening in the evidence inspector (WF-015). Stored traces are redacted by default (ADR-0006 §4). Export to
 * an external tracing backend waits for DR-G2-HD14.
 */
@Component({
  selector: 'app-traces-page',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="page">
      <div class="eyebrow">WF-025 · Models &amp; Operations</div>
      <h1>Trace Explorer</h1>
      <p class="muted">Your own requests, newest first. Questions and answers are stored redacted (length and hash only).</p>
      @if (error()) { <p class="banner error" role="alert">{{ error() }}</p> }
      <div class="card tablewrap">
        <table>
          <caption class="sr-only">Execution traces</caption>
          <thead><tr><th scope="col">Started</th><th scope="col">Endpoint</th><th scope="col">Status</th><th scope="col">Duration (ms)</th><th scope="col">Trace</th></tr></thead>
          <tbody>
            @for (t of items(); track t.traceId) {
              <tr><td>{{ t.startedAt }}</td><td>{{ t.endpoint }}</td>
                <td><span class="tag" [class.bad]="!!t.errorCode">{{ t.status }}{{ t.errorCode ? ' · ' + t.errorCode : '' }}</span></td>
                <td>{{ t.durationMs }}</td>
                <td><a [routerLink]="['/wf-015-evidence', t.traceId]">{{ t.traceId }}</a></td></tr>
            } @empty {
              <tr><td colspan="5" class="muted">{{ loading() ? 'Loading…' : 'No traces yet.' }}</td></tr>
            }
          </tbody>
        </table>
      </div>
      @if (cursor()) { <button type="button" class="btn" (click)="load(cursor())">Older traces</button> }
    </main>
  `,
})
export class TracesPage implements OnInit {
  private readonly api = inject(ApiClient);
  readonly items = signal<TraceSummary[]>([]);
  readonly cursor = signal<string | null>(null);
  readonly loading = signal(false);
  readonly error = signal('');

  ngOnInit(): void {
    void this.load(null);
  }

  async load(before: string | null): Promise<void> {
    this.loading.set(true);
    try {
      const r = await this.api.get<{ items: TraceSummary[]; nextCursor: string | null }>('/api/rag/v1/traces',
        { limit: 20, before: before ?? undefined });
      this.items.update(all => (before ? [...all, ...(r.items ?? [])] : r.items ?? []));
      this.cursor.set(r.nextCursor ?? null);
    } catch (e) {
      this.error.set(e instanceof ApiError ? e.describe() : 'The traces could not be loaded.');
    } finally {
      this.loading.set(false);
    }
  }
}
