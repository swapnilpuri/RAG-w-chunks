import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { ApiClient } from '../core/api-client';

export interface Message {
  /** Unique within the session; used as the @for track key (timestamps can collide). */
  id: number;
  role: 'user' | 'assistant';
  content: string;
  timestamp: Date;
  /** Sources of an answer (M3.1, additive); the evidence drawer (WF-015) shows them. */
  sources?: RagSourceItem[];
  /** The execution trace of the answer, when the API returned one. */
  traceId?: string;
  /** The strategy version that produced the answer. */
  strategyConfigId?: string;
}

/** One source of an answer (docs/api/rag-v1.openapi.yaml RagSource). */
export interface RagSourceItem {
  position: number;
  kind: 'MATCH' | 'ADJACENT';
  rank?: number;
  documentId: string;
  filename: string;
  fileType?: string;
  chunkIndex: number;
  similarity?: number;
  chunkId?: string;
  sourceStart?: number;
  sourceEnd?: number;
  spanStatus?: 'RESOLVED' | 'UNAVAILABLE' | 'INCONSISTENT';
}

/**
 * Response shape returned by demorag's /api/rag/v1/ask (and ask-enhanced)
 * endpoints. See docs/api/rag-v1.openapi.yaml. status, strategyId,
 * correlationId and sources are additive (Batch 2B, HD-06).
 */
export interface RagAskResponse {
  query: string;
  response: string;
  processingTimeMs: number;
  service: 'basic' | 'enhanced';
  features?: {
    adjacentChunks: boolean;
    contextOptimization: boolean;
    deduplication: boolean;
  };
  /** ANSWERED, or NO_EVIDENCE: a deterministic abstention, not an error. */
  status?: 'ANSWERED' | 'NO_EVIDENCE';
  strategyId?: string;
  correlationId?: string;
  sources?: RagSourceItem[];
  traceId?: string;
  strategy?: string;
  strategyConfigId?: string;
}

/** Optional additive request fields (M3.1 strategy, M3.2 knowledge-base scope); omitted keeps the v1 body. */
export interface AskOptions {
  strategy?: string;
  knowledgeBaseIds?: string[];
}

/** RFC 7807 problem detail returned for errors (HD-06). */
export interface RagProblem {
  errorCode?: string;
  detail?: string;
  message?: string;
  correlationId?: string;
}

@Injectable({
  providedIn: 'root'
})
export class Chat {
  private apiUrl = environment.apiUrl;
  private readonly http = inject(HttpClient);
  private readonly api = inject(ApiClient);

  /**
   * POST /api/rag/v1/ask. The body is {query} unless options are given (each only when set), so the v1 request
   * is unchanged. Headers come from the ApiClient: X-API-Key only when a key is configured or signed in, plus a
   * correlation id and a traceparent (ADR-0010 §3).
   */
  sendMessage(message: string, options: AskOptions = {}): Observable<RagAskResponse> {
    const body: Record<string, unknown> = { query: message };
    if (options.strategy) body['strategy'] = options.strategy;
    if (options.knowledgeBaseIds?.length) body['knowledgeBaseIds'] = options.knowledgeBaseIds;
    return this.http.post<RagAskResponse>(`${this.apiUrl}/api/rag/v1/ask`, body,
      { headers: new HttpHeaders(this.api.headers()) });
  }
}
