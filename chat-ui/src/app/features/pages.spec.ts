import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { Type } from '@angular/core';
import { AdminPage } from './admin/admin-page';
import { EvidenceInspector } from './evidence/evidence-inspector';
import { LoginPage } from './login/login-page';
import { ObservabilityPage } from './observability/observability-page';
import { PlaygroundPage } from './playground/playground-page';
import { RegistryPage } from './registry/registry-page';
import { TracesPage } from './traces/traces-page';
import { Session } from '../core/session';

const API = 'http://localhost:8081/api/rag/v1';
const settle = async () => { for (let i = 0; i < 5; i++) await new Promise(r => setTimeout(r)); };

/** The M3.1/M3.2 screens call only the real API (ADR-0010 consequences) and show its errors as such. */
describe('Studio screens', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(withXhr()), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    sessionStorage.clear();
  });

  async function open<T>(type: Type<T>) {
    const fixture = TestBed.createComponent(type);
    fixture.detectChanges();
    await settle();
    return fixture;
  }

  async function text(fixture: { detectChanges(): void; nativeElement: HTMLElement }) {
    await settle();
    fixture.detectChanges();
    return fixture.nativeElement.textContent ?? '';
  }

  it('WF-012 retrieves with every selected strategy, side by side, without generation', async () => {
    const fixture = await open(PlaygroundPage);
    http.expectOne(`${API}/strategies`).flush({ items: [
      { name: 'baseline-dense', configId: 'strategy:baseline-dense:1', legacyId: 'basic-v1', type: 'dense' },
      { name: 'baseline-adjacent', configId: 'strategy:baseline-adjacent:2', legacyId: 'enhanced-v1', type: 'adjacent' }] });
    await settle();
    const page = fixture.componentInstance;
    page.query = 'settlement';
    const run = page.run();
    const requests = http.match(`${API}/retrieve`);
    expect(requests.map(r => r.request.body)).toEqual([{ query: 'settlement', strategy: 'baseline-dense' },
      { query: 'settlement', strategy: 'baseline-adjacent' }]);
    requests[0].flush({ status: 'RETRIEVED', strategy: 'baseline-dense', strategyConfigId: 'strategy:baseline-dense:1',
      retrievalPath: 'ANN_EXACT_RERANK', processingTimeMs: 4, correlationId: 'c', evidence: [{ position: 1, kind: 'MATCH',
        rank: 1, documentId: 'd', filename: 'Payment Gateway.md', chunkIndex: 2, similarity: 0.8, spanStatus: 'RESOLVED' }] });
    requests[1].flush({ errorCode: 'RATE_LIMITED', detail: 'Too many requests.' }, { status: 429, statusText: 'x' });
    await run;
    const shown = await text(fixture);
    expect(shown).toContain('Payment Gateway.md');
    expect(shown).toContain('ANN_EXACT_RERANK');
    expect(shown).toContain('(RATE_LIMITED)');
    expect(fixture.nativeElement.querySelectorAll('section.card').length).toBe(2);
  });

  it('WF-015 loads the trace and resolves a citation to its stored text', async () => {
    const fixture = TestBed.createComponent(EvidenceInspector);
    fixture.componentRef.setInput('mode', 'page');
    fixture.componentRef.setInput('traceId', 'c'.repeat(32));
    fixture.componentRef.setInput('sources', [{ position: 1, kind: 'MATCH', documentId: 'd', filename: 'Guide.md',
      chunkIndex: 0, chunkId: 'd-0', spanStatus: 'RESOLVED' }]);
    fixture.detectChanges();
    http.expectOne(`${API}/traces/${'c'.repeat(32)}`).flush({ traceId: 'c'.repeat(32), status: 'ANSWERED', steps: [
      { index: 0, name: 'retrieve', startedOffsetMs: 1, durationMs: 3, detail: { candidates: 10 } }] });
    expect(await text(fixture)).toContain('retrieve');
    const resolve = fixture.componentInstance.resolve(fixture.componentInstance.sources()[0]);
    http.expectOne(`${API}/citations/d-0`).flush({ chunkId: 'd-0', documentId: 'd', filename: 'Guide.md', chunkIndex: 0,
      spanStatus: 'RESOLVED', sourceStart: 0, sourceEnd: 12, text: 'Exact slice.' });
    await resolve;
    expect(await text(fixture)).toContain('Exact slice.');
  });

  it('WF-015 as a drawer closes on Escape', async () => {
    const fixture = TestBed.createComponent(EvidenceInspector);
    let closed = 0;
    fixture.componentInstance.closed.subscribe(() => closed++);
    fixture.detectChanges();
    fixture.nativeElement.querySelector('[role="dialog"]').dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    expect(closed).toBe(1);
  });

  it('WF-023 lists the registered versions, filtered by kind', async () => {
    const fixture = await open(RegistryPage);
    http.expectOne(r => r.url === `${API}/registry` && r.params.get('limit') === '500' && !r.params.has('kind'))
      .flush({ items: [{ id: 'strategy:baseline-dense:e33df434409f537a', kind: 'STRATEGY', name: 'baseline-dense',
        bodySha256: 'e3', createdAt: '2026-12-12T00:00:00Z', body: { type: 'dense' } }] });
    expect(await text(fixture)).toContain('strategy:baseline-dense:e33df434409f537a');
    fixture.componentInstance.kind.set('PROMPT');
    const load = fixture.componentInstance.load();
    http.expectOne(r => r.url === `${API}/registry` && r.params.get('kind') === 'PROMPT').flush({ items: [] });
    await load;
    expect(await text(fixture)).toContain('No versions registered.');
  });

  it('WF-025 lists the caller\'s traces and pages to older ones', async () => {
    const fixture = await open(TracesPage);
    http.expectOne(r => r.url === `${API}/traces` && !r.params.has('before')).flush({ items: [{ traceId: 'd'.repeat(32),
      endpoint: 'ask', status: 'ANSWERED', startedAt: '2026-12-12T10:00:00Z', durationMs: 12 }], nextCursor: '2026-12-12T10:00:00Z' });
    expect(await text(fixture)).toContain('d'.repeat(32));
    expect(fixture.nativeElement.querySelector('table a').getAttribute('href')).toBe(`/wf-015-evidence/${'d'.repeat(32)}`);
    const older = fixture.componentInstance.load('2026-12-12T10:00:00Z');
    http.expectOne(r => r.url === `${API}/traces` && r.params.get('before') === '2026-12-12T10:00:00Z')
      .flush({ items: [], nextCursor: null });
    await older;
    expect(fixture.componentInstance.items().length).toBe(1);
  });

  it('WF-026 shows the meters to an ADMIN and explains a 403 otherwise', async () => {
    const fixture = await open(ObservabilityPage);
    http.expectOne(`${API}/observability/summary`).flush({ meters: [
      { name: 'rag.query.latency', tags: { strategy: 'basic', status: 'ANSWERED' }, type: 'timer', count: 3, meanMs: 12,
        maxMs: 30, percentilesMs: { p50: 13.4, p95: 31.5, p99: 31.5 } },
      { name: 'rag.query.requests', tags: { strategy: 'basic' }, type: 'counter', count: 3 }] });
    const shown = await text(fixture);
    expect(shown).toContain('rag.query.latency');
    expect(shown).toContain('31.5');
    expect(shown).toContain('DR-G2-HD14');
    const reload = fixture.componentInstance.load();
    http.expectOne(`${API}/observability/summary`).flush({ errorCode: 'FORBIDDEN', detail: 'Requires ADMIN.' },
      { status: 403, statusText: 'Forbidden' });
    await reload;
    expect(await text(fixture)).toContain('requires the ADMIN role');
  });

  it('WF-028 changes a grant through the admin API and refreshes the audit log', async () => {
    const fixture = await open(AdminPage);
    http.expectOne(r => r.url === `${API}/admin/audit`).flush({ items: [] });
    const page = fixture.componentInstance;
    page.kbId = 'kb-hr';
    page.kbSubject = 'apikey:key-0000000b';
    const change = page.change('PUT', page.kbPath());
    const put = http.expectOne(`${API}/admin/knowledge-bases/kb-hr/grants/apikey%3Akey-0000000b/READ`);
    expect(put.request.method).toBe('PUT');
    put.flush({ action: 'KB_GRANT_ADDED', target: 'kb:kb-hr/subject:apikey:key-0000000b/permission:READ', changed: true });
    await change;
    http.expectOne(r => r.url === `${API}/admin/audit`).flush({ items: [{ id: 1, occurredAt: '2026-12-12T10:00:00Z',
      subject: 'apikey:key-0000000a', action: 'KB_GRANT_ADDED', target: 'kb:kb-hr', outcome: 'SUCCEEDED', correlationId: 'c-1' }] });
    const shown = await text(fixture);
    expect(shown).toContain('KB_GRANT_ADDED kb:kb-hr/subject:apikey:key-0000000b/permission:READ: changed.');
    expect(shown).toContain('SUCCEEDED');
  });

  it('WF-028 shows a refusal with its code', async () => {
    const fixture = await open(AdminPage);
    http.expectOne(r => r.url === `${API}/admin/audit`).flush({ errorCode: 'FORBIDDEN', detail: 'The operation requires the ADMIN role.' },
      { status: 403, statusText: 'Forbidden' });
    expect(await text(fixture)).toContain('(FORBIDDEN)');
  });

  it('WF-001 keeps a key that works, in this tab only, and rejects one that does not', async () => {
    const fixture = await open(LoginPage);
    const page = fixture.componentInstance;
    page.key = 'good-key';
    const ok = page.signIn();
    const check = http.expectOne(`${API}/strategies`);
    expect(check.request.headers.get('X-API-Key')).toBe('good-key');
    check.flush({ items: [] });
    await ok;
    expect(sessionStorage.getItem(Session.API_KEY)).toBe('good-key');
    expect(localStorage.getItem(Session.API_KEY)).toBeNull();
    page.key = 'bad-key';
    const bad = page.signIn();
    http.expectOne(`${API}/strategies`).flush({ errorCode: 'UNAUTHORIZED', detail: 'A valid X-API-Key header is required.' },
      { status: 401, statusText: 'Unauthorized' });
    await bad;
    expect(TestBed.inject(Session).apiKey()).toBe('good-key');
    expect(await text(fixture)).toContain('(UNAUTHORIZED)');
    expect(await text(fixture)).toContain('DR-G2-HD11B');
  });
});
