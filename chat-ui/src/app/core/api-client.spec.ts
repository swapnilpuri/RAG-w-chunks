import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApiClient, ApiError, newCorrelationId, newTraceparent, parseEvent, StreamEvent } from './api-client';
import { Session } from './session';

describe('ApiClient (ADR-0010 §3, §5)', () => {
  let api: ApiClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(withXhr()), provideHttpClientTesting()] });
    api = TestBed.inject(ApiClient);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    sessionStorage.clear();
  });

  it('creates valid, distinct W3C traceparents and server-safe correlation ids', () => {
    const a = newTraceparent();
    const b = newTraceparent();
    expect(a).toMatch(/^00-[0-9a-f]{32}-[0-9a-f]{16}-01$/);
    expect(a).not.toBe(b);
    expect(a.slice(3, 35)).not.toMatch(/^0+$/);
    expect(newCorrelationId()).toMatch(/^[A-Za-z0-9._-]{1,64}$/);
  });

  it('sends X-API-Key only when a key is signed in, and never stores it in localStorage', async () => {
    const first = api.get('/api/rag/v1/strategies');
    const anonymous = http.expectOne('http://localhost:8081/api/rag/v1/strategies');
    expect(anonymous.request.headers.has('X-API-Key')).toBeFalse();
    expect(anonymous.request.headers.get('traceparent')).toMatch(/^00-/);
    anonymous.flush({ items: [] });
    await first;
    TestBed.inject(Session).signIn('  key-123  ');
    const second = api.get('/api/rag/v1/strategies');
    const signed = http.expectOne('http://localhost:8081/api/rag/v1/strategies');
    expect(signed.request.headers.get('X-API-Key')).toBe('key-123');
    signed.flush({ items: [] });
    await second;
    expect(sessionStorage.getItem(Session.API_KEY)).toBe('key-123');
    expect(Object.keys(localStorage).some(k => k.startsWith('rag.studio'))).toBeFalse();
  });

  it('omits empty query parameters', async () => {
    const p = api.get('/api/rag/v1/registry', { kind: '', limit: 10, before: undefined });
    const req = http.expectOne(r => r.url === 'http://localhost:8081/api/rag/v1/registry');
    expect(req.request.params.keys()).toEqual(['limit']);
    req.flush({ items: [] });
    await p;
  });

  it('maps a problem detail and Retry-After to an ApiError', async () => {
    const p = api.post('/api/rag/v1/retrieve', { query: 'q' });
    http.expectOne('http://localhost:8081/api/rag/v1/retrieve').flush(
      { errorCode: 'RATE_LIMITED', detail: 'Too many requests.', correlationId: 'c-1' },
      { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '30' } });
    await expectAsync(p).toBeRejectedWith(jasmine.any(ApiError));
    const error = (await p.catch(e => e)) as ApiError;
    expect(error.describe()).toBe('Request failed (RATE_LIMITED): Too many requests. Retry in 30 seconds. Reference: c-1');
  });

  it('parses SSE blocks, including multi-line data and comments', () => {
    expect(parseEvent('event: token\ndata: {"text":"a"}')).toEqual({ event: 'token', data: { text: 'a' } });
    expect(parseEvent('event:done\ndata:{"status":"ANSWERED"}')).toEqual({ event: 'done', data: { status: 'ANSWERED' } });
    expect(parseEvent(': keep-alive')).toBeNull();
    expect(parseEvent('data: line1\ndata: line2')).toEqual({ event: 'message', data: 'line1\nline2' });
  });

  it('streams events in order across chunk boundaries and CRLF line ends', async () => {
    const chunks = ['event: meta\r\ndata: {"strategy":"baseline-dense"}\r\n\r\nevent: tok', 'en\r\ndata: {"text":"A"}\r\n',
      '\r\nevent: token\r\ndata: {"text":"B"}\r\n\r\nevent: done\r\ndata: {"status":"ANSWERED"}'];
    const body = new ReadableStream<Uint8Array>({
      start(controller) {
        for (const c of chunks) controller.enqueue(new TextEncoder().encode(c));
        controller.close();
      },
    });
    const fetchSpy = spyOn(window, 'fetch').and.resolveTo(new Response(body, { status: 200 }));
    const events: StreamEvent[] = [];
    await api.stream('/api/rag/v1/ask/stream', { query: 'q' }, e => events.push(e));
    expect(events.map(e => e.event)).toEqual(['meta', 'token', 'token', 'done']);
    expect(events.slice(1, 3).map(e => (e.data as { text: string }).text).join('')).toBe('AB');
    const init = fetchSpy.calls.mostRecent().args[1] as RequestInit;
    expect((init.headers as Record<string, string>)['Accept']).toBe('text/event-stream');
    expect((init.headers as Record<string, string>)['traceparent']).toMatch(/^00-/);
  });

  it('throws the problem of a refused stream request', async () => {
    spyOn(window, 'fetch').and.resolveTo(new Response(JSON.stringify({ errorCode: 'INVALID_REQUEST', detail: 'Bad.' }),
      { status: 400, headers: { 'Content-Type': 'application/problem+json' } }));
    const error = (await api.stream('/api/rag/v1/ask/stream', {}, () => undefined).catch(e => e)) as ApiError;
    expect(error).toEqual(jasmine.any(ApiError));
    expect((error as ApiError).problem.errorCode).toBe('INVALID_REQUEST');
  });
});
