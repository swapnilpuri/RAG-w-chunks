import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { JsonPipe } from '@angular/common';
import { ApiClient, ApiError } from '../../core/api-client';

export interface RegistryItem {
  id: string;
  kind: string;
  name: string;
  bodySha256: string;
  createdAt: string;
  body: unknown;
}

/**
 * WF-023 Model & Prompt Registry, read-only in M3.1 (FR-MDL-008..011): the content-addressed configuration
 * versions (embedding profiles, models, prompts, strategies, price tables) as stored in rag_config_version. Every
 * trace names these ids. Management arrives in M15.
 */
@Component({
  selector: 'app-registry-page',
  imports: [FormsModule, JsonPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="page">
      <div class="eyebrow">WF-023 · Models &amp; Operations</div>
      <h1>Model &amp; Prompt Registry</h1>
      <p class="muted">Registered configuration versions. Read-only: a version is immutable and its id is the hash of its body.</p>
      <label class="field" style="max-width: 260px"><span>Kind</span>
        <select name="kind" [ngModel]="kind()" (ngModelChange)="kind.set($event); load()">
          <option value="">All kinds</option>
          @for (k of kinds; track k) { <option [value]="k">{{ k }}</option> }
        </select>
      </label>
      @if (error()) { <p class="banner error" role="alert">{{ error() }}</p> }
      <div class="card tablewrap">
        <table>
          <caption class="sr-only">Configuration versions</caption>
          <thead><tr><th scope="col">Kind</th><th scope="col">Name</th><th scope="col">Version id</th><th scope="col">Registered</th><th scope="col">Body</th></tr></thead>
          <tbody>
            @for (i of items(); track i.id) {
              <tr><td><span class="tag">{{ i.kind }}</span></td><td>{{ i.name }}</td><td><code>{{ i.id }}</code></td>
                <td>{{ i.createdAt }}</td>
                <td><details><summary>Show</summary><pre class="detail">{{ i.body | json }}</pre></details></td></tr>
            } @empty {
              <tr><td colspan="5" class="muted">{{ loading() ? 'Loading…' : 'No versions registered.' }}</td></tr>
            }
          </tbody>
        </table>
      </div>
    </main>
  `,
})
export class RegistryPage implements OnInit {
  private readonly api = inject(ApiClient);
  readonly kinds = ['EMBEDDING', 'MODEL', 'PROMPT', 'STRATEGY', 'PRICE'];
  readonly kind = signal('');
  readonly items = signal<RegistryItem[]>([]);
  readonly loading = signal(false);
  readonly error = signal('');

  ngOnInit(): void {
    void this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const r = await this.api.get<{ items: RegistryItem[] }>('/api/rag/v1/registry', { kind: this.kind(), limit: 500 });
      this.items.set(r.items ?? []);
    } catch (e) {
      this.items.set([]);
      this.error.set(e instanceof ApiError ? e.describe() : 'The registry could not be loaded.');
    } finally {
      this.loading.set(false);
    }
  }
}
