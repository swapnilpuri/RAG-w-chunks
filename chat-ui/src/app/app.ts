import { ChangeDetectionStrategy, Component, OnInit, computed, effect, inject, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { filter } from 'rxjs';
import { ApiClient } from './core/api-client';
import { SCREEN_GROUPS, SCREENS, Screen } from './core/screens';
import { Session } from './core/session';

/**
 * The Studio shell (ADR-0010 §1): the prototype's 8-section sidebar (implemented screens are links, the others are
 * listed disabled with their milestone), a breadcrumb, the knowledge-base scope selector and the theme toggle.
 * Each screen renders its own main landmark in the outlet.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, FormsModule],
  templateUrl: './app.html',
  styleUrl: './app.css',
  // Eager like the original root: the preserved chat page (WF-014) mutates plain fields and relies on the default
  // checking of its ancestors; an OnPush shell would skip it after an asynchronous reply.
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class App implements OnInit {
  protected readonly groups = SCREEN_GROUPS;
  protected readonly session = inject(Session);
  private readonly api = inject(ApiClient);
  private readonly router = inject(Router);

  protected readonly knowledgeBases = signal<string[]>([]);
  protected readonly current = signal<Screen | undefined>(SCREENS.find(s => s.id === 'WF-014'));
  protected readonly group = computed(() => SCREEN_GROUPS.find(g => g.screens.includes(this.current() as Screen))?.name);

  constructor() {
    effect(() => document.documentElement.setAttribute('data-theme', this.session.theme()));
    effect(() => {
      this.session.apiKey(); // reload the scope list when the key changes
      void this.loadKnowledgeBases();
    });
    this.router.events.pipe(filter(e => e instanceof NavigationEnd)).subscribe(e => {
      const segment = (e as NavigationEnd).urlAfterRedirects.split(/[/?#]/)[1] ?? '';
      this.current.set(SCREENS.find(s => s.route && s.route === segment) ?? SCREENS.find(s => s.id === 'WF-014'));
    });
  }

  ngOnInit(): void {
    document.documentElement.setAttribute('data-theme', this.session.theme());
  }

  private async loadKnowledgeBases(): Promise<void> {
    try {
      const r = await this.api.get<{ items: { id: string }[] }>('/api/rag/v1/knowledge-bases');
      this.knowledgeBases.set((r.items ?? []).map(i => i.id));
      if (this.session.knowledgeBase() && !this.knowledgeBases().includes(this.session.knowledgeBase())) {
        this.session.setKnowledgeBase('');
      }
    } catch {
      this.knowledgeBases.set([]); // no key yet, or an older API: every readable knowledge base is searched
    }
  }

  protected selectKnowledgeBase(kb: string): void {
    this.session.setKnowledgeBase(kb);
  }

  protected toggleTheme(): void {
    this.session.setTheme(this.session.theme() === 'dark' ? 'light' : 'dark');
  }

  protected number(screen: Screen): string {
    return screen.id.slice(3);
  }
}
