import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { EvidenceInspector } from './evidence-inspector';

/** WF-015 direct route (/wf-015-evidence/:traceId): the inspector for one stored trace. */
@Component({
  selector: 'app-evidence-page',
  imports: [EvidenceInspector, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="page">
      <div class="eyebrow">WF-015 · RAG Studio</div>
      <h1>Retrieval &amp; Evidence Inspector</h1>
      <p class="muted">Inspect a stored execution trace: stages, timings and retrieval decisions. Open it from an
        answer in the chat or the playground to see that answer's sources too.</p>
      <form class="row" (ngSubmit)="open()">
        <label class="field" style="flex: 1">
          <span>Trace id (32 hex characters)</span>
          <input name="traceId" [(ngModel)]="draft" pattern="[0-9a-f]{32}" autocomplete="off" />
        </label>
        <button class="btn primary" type="submit">Open trace</button>
      </form>
      @if (traceId()) {
        <div class="card"><app-evidence-inspector mode="page" [traceId]="traceId()" /></div>
      }
    </main>
  `,
})
export class EvidencePage {
  private readonly router = inject(Router);
  /** Bound from the route parameter (withComponentInputBinding). */
  readonly traceId = input<string | undefined>(undefined);
  draft = '';

  open(): void {
    const id = this.draft.trim().toLowerCase();
    if (/^[0-9a-f]{32}$/.test(id)) void this.router.navigate(['/wf-015-evidence', id]);
  }
}
