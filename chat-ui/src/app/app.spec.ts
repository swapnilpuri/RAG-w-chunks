import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { App } from './app';

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      // The component injects the Chat service, which needs HttpClient (M1.4 repair of a pre-existing failure).
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function send(app: App, text: string) {
    app.userInput = text;
    app.sendMessage();
    return http.expectOne('http://localhost:8081/api/rag/v1/ask');
  }

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  // SA-M1.4-04: the scaffold assertion 'Hello, chat-ui' was superseded by the title the application renders.
  it('should render title', () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('h1')?.textContent).toContain('Chat Interface');
  });

  it('posts the question and shows the answer in a polite live region', () => {
    const fixture = TestBed.createComponent(App);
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
    const fixture = TestBed.createComponent(App);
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
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    send(app, 'unknown topic').flush({ query: 'q', response: '', processingTimeMs: 1, service: 'basic',
      status: 'NO_EVIDENCE' });
    expect(app.messages[1].content).toContain('No matching information was found');
    expect(app.messages[1].content).not.toContain('Sorry');
  });

  it('shows the error code, the retry delay and the reference of a rate-limited request', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    send(app, 'q').flush({ errorCode: 'RATE_LIMITED', detail: 'Too many requests.', correlationId: 'c-1' },
      { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '30' } });
    const content = app.messages[1].content;
    expect(content).toContain('(RATE_LIMITED)');
    expect(content).toContain('retry in 30 seconds');
    expect(content).toContain('Reference: c-1');
  });

  it('shows the error code of an unauthenticated request', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    send(app, 'q').flush({ errorCode: 'UNAUTHORIZED', detail: 'A valid X-API-Key header is required.' },
      { status: 401, statusText: 'Unauthorized' });
    expect(app.messages[1].content).toContain('(UNAUTHORIZED)');
  });
});
