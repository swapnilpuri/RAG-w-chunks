import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { Session } from './core/session';

/** The Studio shell (ADR-0010 §1): sidebar, breadcrumb, knowledge-base scope selector and theme toggle. */
describe('App (Studio shell)', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient(withXhr()), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.match(() => true).forEach(r => r.flush({ items: [] }));
    http.verify();
    sessionStorage.clear();
    document.documentElement.removeAttribute('data-theme');
  });

  async function render() {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('http://localhost:8081/api/rag/v1/knowledge-bases').flush({ items: [{ id: 'kb-default' }, { id: 'kb-hr' }] });
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('should create the app', () => {
    expect(TestBed.createComponent(App).componentInstance).toBeTruthy();
  });

  it('lists all 28 screens: implemented ones as links, the others disabled with their milestone', async () => {
    const el = (await render()).nativeElement as HTMLElement;
    const links = Array.from(el.querySelectorAll('nav.sidebar a.nav'));
    const disabled = Array.from(el.querySelectorAll('nav.sidebar .nav.disabled'));
    expect(links.length).toBe(8);
    expect(disabled.length).toBe(20);
    expect(disabled.every(d => d.getAttribute('aria-disabled') === 'true')).toBeTrue();
    expect(disabled.find(d => d.textContent?.includes('Knowledge Bases'))?.textContent).toContain('M6.1');
    expect(links.map(a => a.getAttribute('href'))).toContain('/wf-014-chat');
    expect(el.querySelectorAll('nav.sidebar .group').length).toBe(8);
    expect(el.querySelector('h1')).toBeNull(); // each screen owns its h1 and main landmark
  });

  it('fills the scope selector with the caller\'s readable knowledge bases and keeps the choice per tab', async () => {
    const fixture = await render();
    const select = (fixture.nativeElement as HTMLElement).querySelector('label.scope select') as HTMLSelectElement;
    expect(Array.from(select.options).map(o => o.value)).toEqual(['', 'kb-default', 'kb-hr']);
    select.value = 'kb-hr';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(TestBed.inject(Session).scope()).toEqual({ knowledgeBaseIds: ['kb-hr'] });
    expect(sessionStorage.getItem(Session.KB)).toBe('kb-hr');
  });

  it('drops a remembered knowledge base the caller can no longer read', async () => {
    TestBed.inject(Session).setKnowledgeBase('kb-gone');
    await render();
    expect(TestBed.inject(Session).knowledgeBase()).toBe('');
  });

  it('toggles the dark theme on the document', async () => {
    const fixture = await render();
    const button = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'))
      .find(b => b.textContent?.includes('Dark theme')) as HTMLButtonElement;
    expect(button.getAttribute('aria-pressed')).toBe('false');
    button.click();
    fixture.detectChanges();
    expect(document.documentElement.getAttribute('data-theme')).toBe('dark');
    expect(button.getAttribute('aria-pressed')).toBe('true');
  });
});
