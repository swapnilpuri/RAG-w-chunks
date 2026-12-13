import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { ApiClient, ApiError } from '../../core/api-client';

export interface MeterRow {
  name: string;
  tags: Record<string, string>;
  type: string;
  count?: number;
  value?: number;
  total?: number;
  meanMs?: number;
  maxMs?: number;
  percentilesMs?: Record<string, number>;
}

/**
 * WF-026 Observability Dashboard (FR-OBS-001..010), in-app summary (ADMIN only): this instance's rag.* meters,
 * read from GET /api/rag/v1/observability/summary. Grafana dashboards and the external trace backend wait for
 * DR-G2-HD14 (ADR-0006 §5); the screen says so rather than show simulated charts.
 */
@Component({
  selector: 'app-observability-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="page">
      <div class="eyebrow">WF-026 · Models &amp; Operations</div>
      <h1>Observability Dashboard</h1>
      <p class="banner">In-app summary of this instance's meters since it started. Dashboards and cross-service traces
        wait for the owner's tracing decision (DR-G2-HD14).</p>
      <button type="button" class="btn" (click)="load()">Refresh</button>
      @if (error()) { <p class="banner error" role="alert">{{ error() }}</p> }
      <section class="card">
        <h2>Latency (ms)</h2>
        <div class="tablewrap"><table>
          <caption class="sr-only">Timers</caption>
          <thead><tr><th scope="col">Meter</th><th scope="col">Tags</th><th scope="col">Count</th><th scope="col">Mean</th><th scope="col">p50 ≤</th><th scope="col">p95 ≤</th><th scope="col">p99 ≤</th><th scope="col">Max</th></tr></thead>
          <tbody>
            @for (m of timers(); track $index) {
              <tr><td>{{ m.name }}</td><td>{{ tags(m) }}</td><td>{{ m.count }}</td><td>{{ m.meanMs }}</td>
                <td>{{ m.percentilesMs?.['p50'] ?? '' }}</td><td>{{ m.percentilesMs?.['p95'] ?? '' }}</td>
                <td>{{ m.percentilesMs?.['p99'] ?? '' }}</td><td>{{ m.maxMs }}</td></tr>
            } @empty { <tr><td colspan="8" class="muted">No observations yet.</td></tr> }
          </tbody>
        </table></div>
      </section>
      <section class="card">
        <h2>Counts and values</h2>
        <div class="tablewrap"><table>
          <caption class="sr-only">Counters, gauges and summaries</caption>
          <thead><tr><th scope="col">Meter</th><th scope="col">Tags</th><th scope="col">Type</th><th scope="col">Value</th></tr></thead>
          <tbody>
            @for (m of others(); track $index) {
              <tr><td>{{ m.name }}</td><td>{{ tags(m) }}</td><td>{{ m.type }}</td><td>{{ m.count ?? m.value ?? m.total }}</td></tr>
            } @empty { <tr><td colspan="4" class="muted">No meters yet.</td></tr> }
          </tbody>
        </table></div>
      </section>
    </main>
  `,
})
export class ObservabilityPage implements OnInit {
  private readonly api = inject(ApiClient);
  readonly meters = signal<MeterRow[]>([]);
  readonly error = signal('');
  readonly timers = computed(() => this.meters().filter(m => m.type === 'timer'));
  readonly others = computed(() => this.meters().filter(m => m.type !== 'timer'));

  ngOnInit(): void {
    void this.load();
  }

  async load(): Promise<void> {
    this.error.set('');
    try {
      const r = await this.api.get<{ meters: MeterRow[] }>('/api/rag/v1/observability/summary');
      this.meters.set(r.meters ?? []);
    } catch (e) {
      this.meters.set([]);
      this.error.set(e instanceof ApiError
        ? (e.status === 403 ? 'The observability summary requires the ADMIN role. ' : '') + e.describe()
        : 'The summary could not be loaded.');
    }
  }

  tags(m: MeterRow): string {
    return Object.entries(m.tags ?? {}).map(([k, v]) => `${k}=${v}`).join(', ');
  }
}
