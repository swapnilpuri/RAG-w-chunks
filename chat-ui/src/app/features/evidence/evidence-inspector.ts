import { ChangeDetectionStrategy, Component, ElementRef, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { JsonPipe } from '@angular/common';
import { ApiClient, ApiError } from '../../core/api-client';
import { RagSourceItem } from '../../services/chat';

/** GET /api/rag/v1/citations/{chunkId} (RagCitation). */
export interface Citation {
  chunkId: string;
  documentId: string;
  filename: string;
  chunkIndex: number;
  knowledgeBaseId?: string;
  embeddingProfileId?: string;
  sourceStart?: number;
  sourceEnd?: number;
  spanStatus: string;
  text?: string;
}

/** GET /api/rag/v1/traces/{traceId}: the stored (redacted) trace and its steps. */
export interface TraceDetail {
  traceId: string;
  status?: string;
  endpoint?: string;
  strategyConfigId?: string;
  durationMs?: number;
  steps: { index: number; name: string; startedOffsetMs?: number; durationMs?: number; detail?: unknown }[];
  [key: string]: unknown;
}

/**
 * WF-015 Retrieval & Evidence Inspector (FR-CHAT-002..004): the ranked sources of an answer with their spans, each
 * resolvable to its stored text, and the stored execution trace (stage timings and decisions). As a drawer inside
 * WF-014 and WF-012 it is a modal dialog: focus moves to it when it opens, Escape closes it, and focus returns to
 * the opener (the host restores it). As the direct route it renders inline.
 */
@Component({
  selector: 'app-evidence-inspector',
  imports: [JsonPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    :host { display: block; }
    .drawer { position: fixed; inset: 0 0 0 auto; width: min(560px, 100vw); background: var(--panel); color: var(--ink);
      border-left: 1px solid var(--line); box-shadow: -6px 0 24px #0002; overflow: auto; padding: 20px; z-index: 10; }
    .scrim { position: fixed; inset: 0; background: #0004; z-index: 9; }
    ol { padding-left: 20px; }
    li { margin: 8px 0; }
  `,
  template: `
    @if (mode() === 'drawer') { <div class="scrim" (click)="closed.emit()" aria-hidden="true"></div> }
    <section [class.drawer]="mode() === 'drawer'" [attr.role]="mode() === 'drawer' ? 'dialog' : null"
             [attr.aria-modal]="mode() === 'drawer' ? 'true' : null" aria-labelledby="evidence-title"
             (keydown.escape)="closed.emit()">
      <div class="row" style="justify-content: space-between">
        <h2 id="evidence-title">Retrieval &amp; evidence</h2>
        @if (mode() === 'drawer') {
          <button #closeButton type="button" class="btn" (click)="closed.emit()">Close</button>
        }
      </div>
      @if (sources().length) {
        <h3 class="eyebrow">Sources ({{ sources().length }})</h3>
        <ol>
          @for (s of sources(); track s.position) {
            <li>
              <strong>{{ s.filename }}</strong> · chunk {{ s.chunkIndex }}
              <span class="tag">{{ s.kind }}</span>
              @if (s.similarity !== undefined) { <span class="muted"> similarity {{ s.similarity.toFixed(3) }}</span> }
              @if (s.spanStatus) {
                <span class="tag" [class.good]="s.spanStatus === 'RESOLVED'">span {{ s.spanStatus }}</span>
              }
              @if (s.chunkId) {
                <div><button type="button" class="btn" (click)="resolve(s)">Show source text</button></div>
              }
              @if (citations()[s.chunkId ?? '']; as c) {
                <pre class="detail" [attr.aria-label]="'Source text of ' + s.filename">{{ c.text ?? '(no text)' }}</pre>
                <div class="muted">[{{ c.sourceStart ?? '?' }}, {{ c.sourceEnd ?? '?' }}) · {{ c.embeddingProfileId }}</div>
              }
            </li>
          }
        </ol>
      } @else if (mode() === 'drawer') {
        <p class="muted">This answer has no sources.</p>
      }
      @if (traceId()) {
        <h3 class="eyebrow">Execution trace {{ traceId() }}</h3>
        @if (trace(); as t) {
          <p>{{ t.status }} · {{ t.endpoint }} · {{ t.durationMs }} ms · {{ t.strategyConfigId }}</p>
          <div class="tablewrap"><table>
            <caption class="sr-only">Pipeline stages</caption>
            <thead><tr><th scope="col">Stage</th><th scope="col">Start (ms)</th><th scope="col">Duration (ms)</th><th scope="col">Decisions</th></tr></thead>
            <tbody>
              @for (step of t.steps; track step.index) {
                <tr><td>{{ step.name }}</td><td>{{ step.startedOffsetMs }}</td><td>{{ step.durationMs }}</td>
                  <td><pre class="detail">{{ step.detail | json }}</pre></td></tr>
              }
            </tbody>
          </table></div>
        }
      } @else {
        <p class="muted">No execution trace was returned for this request.</p>
      }
      @if (error()) { <p class="banner error" role="alert">{{ error() }}</p> }
    </section>
  `,
})
export class EvidenceInspector {
  private readonly api = inject(ApiClient);
  readonly mode = input<'drawer' | 'page'>('drawer');
  readonly traceId = input<string | undefined>(undefined);
  readonly sources = input<RagSourceItem[]>([]);
  readonly closed = output<void>();
  readonly trace = signal<TraceDetail | null>(null);
  readonly citations = signal<Record<string, Citation>>({});
  readonly error = signal<string>('');
  private readonly closeButton = viewChild<ElementRef<HTMLButtonElement>>('closeButton');

  constructor() {
    effect(() => {
      const id = this.traceId();
      this.trace.set(null);
      if (id) void this.load(id);
    });
    effect(() => this.closeButton()?.nativeElement.focus());
  }

  private async load(id: string): Promise<void> {
    try {
      this.trace.set(await this.api.get<TraceDetail>(`/api/rag/v1/traces/${encodeURIComponent(id)}`));
    } catch (e) {
      this.error.set(e instanceof ApiError ? e.describe() : 'The trace could not be loaded.');
    }
  }

  async resolve(s: RagSourceItem): Promise<void> {
    if (!s.chunkId) return;
    try {
      const c = await this.api.get<Citation>(`/api/rag/v1/citations/${encodeURIComponent(s.chunkId)}`);
      this.citations.update(all => ({ ...all, [s.chunkId as string]: c }));
    } catch (e) {
      this.error.set(e instanceof ApiError ? e.describe() : 'The citation could not be resolved.');
    }
  }
}
