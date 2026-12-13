import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiClient, ApiError } from '../../core/api-client';
import { Session } from '../../core/session';
import { RagSourceItem } from '../../services/chat';
import { StrategyItem } from '../chat/chat-page';
import { EvidenceInspector } from '../evidence/evidence-inspector';

/** POST /api/rag/v1/retrieve (RagRetrieveResponse). */
export interface RetrieveResult {
  status: string;
  strategy: string;
  strategyConfigId: string;
  retrievalPath?: string;
  fallbackReason?: string | null;
  processingTimeMs: number;
  correlationId: string;
  traceId?: string | null;
  evidence: (RagSourceItem & { knowledgeBaseId?: string })[];
}

interface Column {
  strategy: StrategyItem;
  result?: RetrieveResult;
  error?: string;
}

/**
 * WF-012 Retrieval Playground (FR-RET-020): one query against one or more registered strategies, retrieval only
 * (no generation), shown side by side with each version id, path and ranked evidence. Each run embeds the query
 * once per strategy, so it is counted against the question budget like a question.
 */
@Component({
  selector: 'app-playground-page',
  imports: [FormsModule, EvidenceInspector],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `.cols { display: grid; grid-template-columns: repeat(auto-fit, minmax(380px, 1fr)); gap: 16px; }`,
  template: `
    <main class="page">
      <div class="eyebrow">WF-012 · Indexing &amp; Retrieval</div>
      <h1>Retrieval Playground</h1>
      <p class="muted">Compare the evidence each strategy version retrieves for one query, without generating an answer.
        Each strategy embeds the query once and counts against your question budget.</p>
      <form class="card" (ngSubmit)="run()">
        <label class="field"><span>Query</span>
          <textarea name="query" [(ngModel)]="query" rows="2" maxlength="4000" required></textarea></label>
        <fieldset class="row" style="border: 0">
          <legend class="muted">Strategies</legend>
          @for (s of strategies(); track s.configId) {
            <label class="row"><input type="checkbox" [checked]="selected.has(s.name)" (change)="toggle(s.name)" />
              {{ s.name }} <span class="muted">{{ s.configId }}</span></label>
          } @empty { <span class="muted">No strategies are available (sign in first?).</span> }
        </fieldset>
        <button class="btn primary" type="submit" [disabled]="!query.trim() || !selected.size || busy()">Retrieve</button>
      </form>
      @if (error()) { <p class="banner error" role="alert">{{ error() }}</p> }
      <div class="cols" aria-live="polite">
        @for (c of columns(); track c.strategy.name) {
          <section class="card" [attr.aria-label]="'Results of ' + c.strategy.name">
            <h2>{{ c.strategy.name }}</h2>
            @if (c.result; as r) {
              <p class="muted">{{ r.strategyConfigId }} · {{ r.retrievalPath }} · {{ r.processingTimeMs }} ms
                @if (r.fallbackReason) { · fallback {{ r.fallbackReason }} }</p>
              <p><span class="tag" [class.good]="r.status === 'RETRIEVED'">{{ r.status }}</span>
                {{ r.evidence.length }} item(s)
                <button type="button" class="btn" (click)="inspect(r, $event)">Inspect evidence</button></p>
              <div class="tablewrap"><table>
                <caption class="sr-only">Evidence retrieved by {{ c.strategy.name }}</caption>
                <thead><tr><th scope="col">#</th><th scope="col">Kind</th><th scope="col">Document</th><th scope="col">Chunk</th><th scope="col">Similarity</th><th scope="col">Span</th></tr></thead>
                <tbody>
                  @for (e of r.evidence; track e.position) {
                    <tr><td>{{ e.position }}</td><td>{{ e.kind }}{{ e.rank ? ' #' + e.rank : '' }}</td><td>{{ e.filename }}</td>
                      <td>{{ e.chunkIndex }}</td><td>{{ e.similarity !== undefined ? e.similarity.toFixed(3) : '' }}</td><td>{{ e.spanStatus }}</td></tr>
                  }
                </tbody>
              </table></div>
            } @else if (c.error) { <p class="banner error">{{ c.error }}</p> } @else { <p class="muted">Running…</p> }
          </section>
        }
      </div>
      @if (inspected(); as r) {
        <app-evidence-inspector [traceId]="r.traceId ?? undefined" [sources]="r.evidence" (closed)="close()" />
      }
    </main>
  `,
})
export class PlaygroundPage implements OnInit {
  private readonly api = inject(ApiClient);
  private readonly session = inject(Session);
  readonly strategies = signal<StrategyItem[]>([]);
  readonly columns = signal<Column[]>([]);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly inspected = signal<RetrieveResult | null>(null);
  readonly selected = new Set<string>();
  query = '';

  async ngOnInit(): Promise<void> {
    try {
      const r = await this.api.get<{ items: StrategyItem[] }>('/api/rag/v1/strategies');
      this.strategies.set(r.items ?? []);
      for (const s of this.strategies()) this.selected.add(s.name);
    } catch (e) {
      this.error.set(e instanceof ApiError ? e.describe() : 'The strategies could not be loaded.');
    }
  }

  toggle(name: string): void {
    if (this.selected.has(name)) this.selected.delete(name); else this.selected.add(name);
  }

  async run(): Promise<void> {
    const chosen = this.strategies().filter(s => this.selected.has(s.name));
    this.busy.set(true);
    this.columns.set(chosen.map(strategy => ({ strategy })));
    await Promise.all(chosen.map(async (strategy, i) => {
      let column: Column;
      try {
        const result = await this.api.post<RetrieveResult>('/api/rag/v1/retrieve',
          { query: this.query, strategy: strategy.name, ...this.session.scope() });
        column = { strategy, result };
      } catch (e) {
        column = { strategy, error: e instanceof ApiError ? e.describe() : 'Retrieval failed.' };
      }
      this.columns.update(cols => cols.map((c, j) => (j === i ? column : c)));
    }));
    this.busy.set(false);
  }

  private opener: HTMLElement | null = null;

  inspect(r: RetrieveResult, event: Event): void {
    this.opener = event.currentTarget as HTMLElement;
    this.inspected.set(r);
  }

  /** Closes the drawer and returns focus to the button that opened it (ADR-0010 §6). */
  close(): void {
    this.inspected.set(null);
    const opener = this.opener;
    this.opener = null;
    setTimeout(() => opener?.focus());
  }
}
