import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../environments/environment';
import { Session } from './session';

/** RFC 7807 problem detail (HD-06). */
export interface Problem {
  status?: number;
  errorCode?: string;
  detail?: string;
  message?: string;
  correlationId?: string;
  traceId?: string;
}

/** A failed API call: the HTTP status, the problem detail (if any) and the Retry-After delay of a 429. */
export class ApiError extends Error {
  constructor(readonly status: number, readonly problem: Problem, readonly retryAfter: string | null) {
    super(problem.errorCode ? `${problem.errorCode}: ${problem.detail || problem.message || ''}`.trim()
      : `HTTP ${status}`);
  }

  /** One line for the screen: code, detail, retry delay and the reference to quote. */
  describe(): string {
    if (this.status === 0) {
      return 'The API could not be reached. Make sure the backend server is running.';
    }
    const p = this.problem;
    return (p.errorCode ? `Request failed (${p.errorCode}): ${p.detail || p.message || ''}`.trim() : `Request failed (HTTP ${this.status}).`)
      + (this.status === 429 && this.retryAfter ? ` Retry in ${this.retryAfter} seconds.` : '')
      + (p.correlationId ? ` Reference: ${p.correlationId}` : '');
  }
}

/** One server-sent event of /ask/stream. */
export interface StreamEvent {
  event: string;
  data: unknown;
}

function hex(bytes: number): string {
  const b = new Uint8Array(bytes);
  globalThis.crypto.getRandomValues(b);
  return Array.from(b, x => x.toString(16).padStart(2, '0')).join('');
}

/** A fresh W3C traceparent (version 00, sampled); the server starts its trace from it (ADR-0006 §2). */
export function newTraceparent(): string {
  let trace = hex(16);
  let span = hex(8);
  // All-zero ids are invalid; the chance is negligible, but never send one.
  if (/^0+$/.test(trace)) trace = '1'.padStart(32, '0');
  if (/^0+$/.test(span)) span = '1'.padStart(16, '0');
  return `00-${trace}-${span}-01`;
}

/** A correlation id the server accepts as given ([A-Za-z0-9._-]{1,64}). */
export function newCorrelationId(): string {
  return `studio-${hex(8)}`;
}

/**
 * The one HTTP path of the Studio (ADR-0010 §3): every request carries X-Correlation-Id and a fresh traceparent,
 * plus X-API-Key when a key is configured; errors become {@link ApiError}s with the problem detail. Streaming uses
 * fetch + ReadableStream, because EventSource cannot POST or send headers (ADR-0010 §5).
 */
@Injectable({ providedIn: 'root' })
export class ApiClient {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);
  readonly base = environment.apiUrl;

  headers(): Record<string, string> {
    const h: Record<string, string> = { 'X-Correlation-Id': newCorrelationId(), traceparent: newTraceparent() };
    const key = this.session.effectiveKey();
    if (key) {
      h['X-API-Key'] = key;
    }
    return h;
  }

  get<T>(path: string, params: Record<string, string | number | undefined> = {}): Promise<T> {
    let query = new HttpParams();
    for (const [k, v] of Object.entries(params)) {
      if (v !== undefined && v !== '') query = query.set(k, String(v));
    }
    return this.call(this.http.get<T>(this.base + path, { headers: new HttpHeaders(this.headers()), params: query }));
  }

  post<T>(path: string, body: unknown): Promise<T> {
    return this.call(this.http.post<T>(this.base + path, body, { headers: new HttpHeaders(this.headers()) }));
  }

  put<T>(path: string): Promise<T> {
    return this.call(this.http.put<T>(this.base + path, null, { headers: new HttpHeaders(this.headers()) }));
  }

  delete<T>(path: string): Promise<T> {
    return this.call(this.http.delete<T>(this.base + path, { headers: new HttpHeaders(this.headers()) }));
  }

  private async call<T>(request: import('rxjs').Observable<T>): Promise<T> {
    try {
      return await firstValueFrom(request);
    } catch (e) {
      if (e instanceof HttpErrorResponse) {
        const problem: Problem = e.error && typeof e.error === 'object' ? e.error : {};
        throw new ApiError(e.status, problem, e.headers?.get('Retry-After') ?? null);
      }
      throw e;
    }
  }

  /**
   * POSTs to a text/event-stream endpoint and calls {@code onEvent} for each event, in order. A non-2xx response
   * (a validation failure before the stream) is thrown as an {@link ApiError}.
   */
  async stream(path: string, body: unknown, onEvent: (e: StreamEvent) => void, signal?: AbortSignal): Promise<void> {
    let response: Response;
    try {
      response = await fetch(this.base + path, {
        method: 'POST', body: JSON.stringify(body), signal,
        headers: { ...this.headers(), 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      });
    } catch (e) {
      if ((e as Error)?.name === 'AbortError') throw e;
      throw new ApiError(0, {}, null);
    }
    if (!response.ok || !response.body) {
      let problem: Problem = {};
      try {
        problem = await response.json();
      } catch {
        /* not a problem detail */
      }
      throw new ApiError(response.status, problem, response.headers.get('Retry-After'));
    }
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = '';
    for (;;) {
      const { value, done } = await reader.read();
      if (value) {
        buffer += value.replace(/\r\n/g, '\n');
        let end: number;
        while ((end = buffer.indexOf('\n\n')) >= 0) {
          const parsed = parseEvent(buffer.slice(0, end));
          buffer = buffer.slice(end + 2);
          if (parsed) onEvent(parsed);
        }
      }
      if (done) break;
    }
    const last = parseEvent(buffer);
    if (last) onEvent(last);
  }
}

/** Parses one SSE block ("event:" and "data:" lines); comments and empty blocks are skipped. */
export function parseEvent(block: string): StreamEvent | null {
  let event = 'message';
  const data: string[] = [];
  for (const line of block.split('\n')) {
    if (line.startsWith('event:')) event = line.slice(6).trim();
    else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''));
  }
  if (!data.length) return null;
  const text = data.join('\n');
  try {
    return { event, data: JSON.parse(text) };
  } catch {
    return { event, data: text };
  }
}
