import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ChatPage } from './chat-page';
import { Session } from '../../core/session';

// SA-M3-19: these tests were moved from app.spec.ts (subject App) when the chat became the WF-014 page inside the
// Studio shell (ADR-0010 §2). Their assertions are unchanged; the shell has its own spec (app.spec.ts). The page now
// also asks for the strategy list on start (the selector), which afterEach answers before http.verify().
describe('ChatPage (WF-014, the preserved chat)', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ChatPage],
      // The component injects the Chat service, which needs HttpClient (M1.4 repair of a pre-existing failure).
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.match(r => r.url.endsWith('/api/rag/v1/strategies')).forEach(r => r.flush({ items: [] }));
    http.verify();
    sessionStorage.clear();
  });

  function send(app: ChatPage, text: string) {
    app.userInput = text;
    app.sendMessage();
    return http.expectOne('http://localhost:8081/api/rag/v1/ask');
  }

  it('should create the chat page', () => {
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  // SA-M1.4-04: the scaffold assertion 'Hello, chat-ui' was superseded by the title the application renders.
  it('should render title', () => {
    const fixture = TestBed.createComponent(ChatPage);
    fixture.detectChanges();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('h1')?.textContent).toContain('Chat Interface');
  });

  it('posts the question and shows the answer in a polite live region', () => {
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    const req = send(app, 'What is the settlement time?');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ query: 'What is the settlement time?' });
    expect(req.request.headers.has('X-API-Key')).toBeFalse();
    req.flush({ query: 'q', response: 'Settlement runs at 18:00 UTC.', processingTimeMs: 5, service: 'basic',
      status: 'ANSWERED' });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const log = el.querySelector('[role="log"]');
    expect(log?.getAttribute('aria-live')).toBe('polite');
    expect(log?.textContent).toContain('Settlement runs at 18:00 UTC.');
    expect(app.isLoading).toBeFalse();
  });

  it('renders two messages sent in the same millisecond as two entries (unique track key)', () => {
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    const warn = spyOn(console, 'warn').and.callThrough();
    send(app, 'first').flush({ query: 'q', response: 'one', processingTimeMs: 1, service: 'basic' });
    send(app, 'second').flush({ query: 'q', response: 'two', processingTimeMs: 1, service: 'basic' });
    const sameMillisecond = new Date(2026, 0, 1);
    app.messages.forEach(m => (m.timestamp = sameMillisecond));
    fixture.detectChanges();
    // Angular reports duplicated @for track keys (NG0955) in development mode.
    expect(warn.calls.allArgs().map(a => String(a[0]))).not.toContain(jasmine.stringContaining('NG0955'));
    const texts = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('.message-text'))
      .map(e => e.textContent?.trim());
    expect(texts).toEqual(['first', 'one', 'second', 'two']);
    expect(new Set(app.messages.map(m => m.id)).size).toBe(4);
  });

  it('shows an abstention as such, not as an error', () => {
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    send(app, 'unknown topic').flush({ query: 'q', response: '', processingTimeMs: 1, service: 'basic',
      status: 'NO_EVIDENCE' });
    expect(app.messages[1].content).toContain('No matching information was found');
    expect(app.messages[1].content).not.toContain('Sorry');
  });

  it('shows the error code, the retry delay and the reference of a rate-limited request', () => {
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    send(app, 'q').flush({ errorCode: 'RATE_LIMITED', detail: 'Too many requests.', correlationId: 'c-1' },
      { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '30' } });
    const content = app.messages[1].content;
    expect(content).toContain('(RATE_LIMITED)');
    expect(content).toContain('retry in 30 seconds');
    expect(content).toContain('Reference: c-1');
  });

  it('shows the error code of an unauthenticated request', () => {
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    send(app, 'q').flush({ errorCode: 'UNAUTHORIZED', detail: 'A valid X-API-Key header is required.' },
      { status: 401, statusText: 'Unauthorized' });
    expect(app.messages[1].content).toContain('(UNAUTHORIZED)');
  });

  // --- M3.1 additions (WF-014): strategy selector, knowledge-base scope, sources and the evidence drawer ---

  it('offers the registered strategies and sends the chosen one, keeping the v1 body by default', async () => {
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    fixture.detectChanges();
    http.expectOne('http://localhost:8081/api/rag/v1/strategies').flush({ items: [
      { name: 'baseline-dense', configId: 'strategy:baseline-dense:e33df434409f537a', legacyId: 'basic-v1', type: 'dense' },
      { name: 'baseline-adjacent', configId: 'strategy:baseline-adjacent:ae8c333b8a699ee0', legacyId: 'enhanced-v1', type: 'adjacent' }] });
    await fixture.whenStable();
    fixture.detectChanges();
    const options = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('select option')).map(o => o.textContent?.trim());
    expect(options.length).toBe(3);
    expect(options[1]).toContain('strategy:baseline-dense:e33df434409f537a');
    app.strategy = 'baseline-adjacent';
    const req = send(app, 'q');
    expect(req.request.body).toEqual({ query: 'q', strategy: 'baseline-adjacent' });
    req.flush({ query: 'q', response: 'a', processingTimeMs: 1, service: 'enhanced' });
  });

  it('sends the knowledge base selected in the shell and a traceparent on every question', () => {
    TestBed.inject(Session).setKnowledgeBase('kb-hr');
    const fixture = TestBed.createComponent(ChatPage);
    const req = send(fixture.componentInstance, 'q');
    expect(req.request.body).toEqual({ query: 'q', knowledgeBaseIds: ['kb-hr'] });
    expect(req.request.headers.get('traceparent')).toMatch(/^00-[0-9a-f]{32}-[0-9a-f]{16}-01$/);
    expect(req.request.headers.get('X-Correlation-Id')).toMatch(/^[A-Za-z0-9._-]{1,64}$/);
    req.flush({ query: 'q', response: 'a', processingTimeMs: 1, service: 'basic' });
  });

  it('keeps the sources and trace of an answer and opens them in the evidence drawer', () => {
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    send(app, 'q').flush({ query: 'q', response: 'Settlement runs at 18:00 UTC.', processingTimeMs: 1, service: 'basic',
      status: 'ANSWERED', traceId: 'a'.repeat(32), sources: [{ position: 1, kind: 'MATCH', rank: 1, documentId: 'd',
        filename: 'Payment Gateway.md', chunkIndex: 0, chunkId: 'd-0', spanStatus: 'RESOLVED', similarity: 0.82 }] });
    fixture.detectChanges();
    const button = (fixture.nativeElement as HTMLElement).querySelector('.message-evidence button') as HTMLButtonElement;
    expect(button.textContent).toContain('Inspect evidence');
    button.click();
    fixture.detectChanges();
    http.expectOne(`http://localhost:8081/api/rag/v1/traces/${'a'.repeat(32)}`).flush({ traceId: 'a'.repeat(32), steps: [] });
    const dialog = (fixture.nativeElement as HTMLElement).querySelector('[role="dialog"]');
    expect(dialog?.getAttribute('aria-modal')).toBe('true');
    expect(dialog?.textContent).toContain('Payment Gateway.md');
    app.closeEvidence();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="dialog"]')).toBeNull();
  });

  it('streams an answer token by token when streaming is on (FR-CHAT-005)', async () => {
    const sse = 'event: meta\ndata: {"strategy":"baseline-dense","traceId":"' + 'b'.repeat(32) + '"}\n\n'
      + 'event: token\ndata: {"text":"Settlement "}\n\nevent: token\ndata: {"text":"runs at 18:00 UTC."}\n\n'
      + 'event: citations\ndata: {"sources":[]}\n\nevent: done\ndata: {"status":"ANSWERED"}\n\n';
    const fetchSpy = spyOn(window, 'fetch').and.resolveTo(new Response(sse, { status: 200,
      headers: { 'Content-Type': 'text/event-stream' } }));
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    app.streaming = true;
    app.userInput = 'When does settlement run?';
    app.sendMessage();
    await fixture.whenStable();
    for (let i = 0; i < 20 && app.isLoading; i++) await new Promise(r => setTimeout(r, 5));
    const [url, init] = fetchSpy.calls.mostRecent().args as [string, RequestInit];
    expect(url).toBe('http://localhost:8081/api/rag/v1/ask/stream');
    expect(JSON.parse(init.body as string)).toEqual({ query: 'When does settlement run?' });
    expect(app.messages[1].content).toBe('Settlement runs at 18:00 UTC.');
    expect(app.messages[1].traceId).toBe('b'.repeat(32));
    expect(app.isLoading).toBeFalse();
  });

  it('shows a streamed error event with its code and reference', async () => {
    spyOn(window, 'fetch').and.resolveTo(new Response(
      'event: meta\ndata: {}\n\nevent: error\ndata: {"errorCode":"PROVIDER_TIMEOUT","detail":"The model did not answer in time.","correlationId":"c-9"}\n\n',
      { status: 200 }));
    const fixture = TestBed.createComponent(ChatPage);
    const app = fixture.componentInstance;
    app.streaming = true;
    app.userInput = 'q';
    app.sendMessage();
    for (let i = 0; i < 20 && app.isLoading; i++) await new Promise(r => setTimeout(r, 5));
    expect(app.messages[1].content).toContain('(PROVIDER_TIMEOUT)');
    expect(app.messages[1].content).toContain('Reference: c-9');
  });
});
