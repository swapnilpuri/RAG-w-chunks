import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export interface Message {
  /** Unique within the session; used as the @for track key (timestamps can collide). */
  id: number;
  role: 'user' | 'assistant';
  content: string;
  timestamp: Date;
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
  sources?: unknown[];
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
  private apiKey = environment.apiKey;

  constructor(private http: HttpClient) { }

  sendMessage(message: string): Observable<RagAskResponse> {
    const headers = this.apiKey ? new HttpHeaders({ 'X-API-Key': this.apiKey }) : undefined;
    return this.http.post<RagAskResponse>(`${this.apiUrl}/api/rag/v1/ask`, { query: message }, { headers });
  }
}
