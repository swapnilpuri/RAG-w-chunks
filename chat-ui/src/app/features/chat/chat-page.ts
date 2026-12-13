import { ChangeDetectionStrategy, Component, ElementRef, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Chat, Message, RagProblem, RagSourceItem } from '../../services/chat';
import { ApiClient, ApiError } from '../../core/api-client';
import { Session } from '../../core/session';
import { EvidenceInspector } from '../evidence/evidence-inspector';

/** One registered strategy (GET /api/rag/v1/strategies). */
export interface StrategyItem {
  name: string;
  configId: string;
  legacyId: string;
  type: string;
}

/**
 * WF-014 RAG Chat Studio (FR-CHAT-001..006). The existing chat, preserved at "/" (ADR-0010 §2): the same request,
 * answer, abstention and error behaviour. Additions: a strategy selector (default: the server's default, so the
 * v1 body is unchanged), opt-in streaming (FR-CHAT-005; tokens appear as they arrive in a polite live region), the
 * sources of each answer and the evidence drawer (WF-015). The knowledge-base scope comes from the shell.
 */
@Component({
  selector: 'app-chat-page',
  imports: [CommonModule, FormsModule, EvidenceInspector],
  templateUrl: './chat-page.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './chat-page.css'
})
export class ChatPage implements OnInit {
  protected readonly title = signal('Chat Interface');
  messages: Message[] = [];
  userInput: string = '';
  isLoading: boolean = false;
  private nextId = 0;

  /** '' = the server default strategy (the v1 request body). */
  strategy = '';
  streaming = false;
  strategies: StrategyItem[] = [];
  /** The message whose evidence is open in the drawer. */
  inspected: Message | null = null;
  private opener: HTMLElement | null = null;

  private readonly chatService = inject(Chat);
  private readonly api = inject(ApiClient);
  private readonly session = inject(Session);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  ngOnInit(): void {
    // The selector is optional: without the list (an older API, or no key yet) the default strategy is used.
    this.api.get<{ items: StrategyItem[] }>('/api/rag/v1/strategies')
      .then(r => (this.strategies = r.items ?? []))
      .catch(() => (this.strategies = []));
  }

  sendMessage(): void {
    if (!this.userInput.trim() || this.isLoading) {
      return;
    }

    const userMessage: Message = {
      id: this.nextId++,
      role: 'user',
      content: this.userInput,
      timestamp: new Date()
    };

    this.messages.push(userMessage);
    const messageText = this.userInput;
    this.userInput = '';
    this.isLoading = true;

    const options = { strategy: this.strategy || undefined, ...this.session.scope() };
    if (this.streaming) {
      void this.stream(messageText, options);
      return;
    }

    this.chatService.sendMessage(messageText, options).subscribe({
      next: (response) => {
        // NO_EVIDENCE is an abstention (no relevant documents), shown as such; it is not an error.
        const content = response.status === 'NO_EVIDENCE'
          ? `No matching information was found in the ingested documents. ${response.response || ''}`.trim()
          : response.response || 'No response';
        const assistantMessage: Message = {
          id: this.nextId++,
          role: 'assistant',
          content,
          timestamp: new Date(),
          sources: response.sources ?? [],
          traceId: response.traceId,
          strategyConfigId: response.strategyConfigId
        };
        this.messages.push(assistantMessage);
        this.isLoading = false;
      },
      error: (error: HttpErrorResponse) => {
        // Status only: the response body may echo the question (AC-FR-OBS-012).
        console.error('Error sending message: HTTP', error.status);
        // Errors are problem details with a stable errorCode and a correlation id (HD-06).
        const problem: RagProblem | undefined = typeof error.error === 'object' ? error.error : undefined;
        const content = problem?.errorCode
          ? `Sorry, the request failed (${problem.errorCode}): ${problem.detail || problem.message || ''}`.trim()
            + (error.status === 429 && error.headers?.get('Retry-After')
              ? ` Please retry in ${error.headers.get('Retry-After')} seconds.` : '')
            + (problem.correlationId ? ` Reference: ${problem.correlationId}` : '')
          : `Sorry, there was an error processing your request. Please make sure the backend server is running. ${error.message || error.statusText || 'Unknown error'}`;
        const errorMessage: Message = {
          id: this.nextId++,
          role: 'assistant',
          content,
          timestamp: new Date()
        };
        this.messages.push(errorMessage);
        this.isLoading = false;
      }
    });
  }

  /** POST /ask/stream: the answer grows token by token; an error event ends it with the problem's code. */
  private async stream(query: string, options: { strategy?: string; knowledgeBaseIds?: string[] }): Promise<void> {
    const body: Record<string, unknown> = { query };
    if (options.strategy) body['strategy'] = options.strategy;
    if (options.knowledgeBaseIds?.length) body['knowledgeBaseIds'] = options.knowledgeBaseIds;
    const answer: Message = { id: this.nextId++, role: 'assistant', content: '', timestamp: new Date(), sources: [] };
    this.messages.push(answer);
    let status = '';
    try {
      await this.api.stream('/api/rag/v1/ask/stream', body, e => {
        const data = (e.data ?? {}) as Record<string, unknown>;
        if (e.event === 'meta') {
          answer.traceId = data['traceId'] as string | undefined;
          answer.strategyConfigId = data['strategyConfigId'] as string | undefined;
        } else if (e.event === 'token') {
          answer.content += String(data['text'] ?? '');
        } else if (e.event === 'citations') {
          answer.sources = (data['sources'] as RagSourceItem[]) ?? [];
        } else if (e.event === 'done') {
          status = String(data['status'] ?? '');
        } else if (e.event === 'error') {
          answer.content = `Sorry, the request failed (${data['errorCode']}): ${data['detail'] ?? ''}`.trim()
            + (data['correlationId'] ? ` Reference: ${data['correlationId']}` : '');
        }
        this.messages = [...this.messages];
      });
      if (status === 'NO_EVIDENCE') {
        answer.content = `No matching information was found in the ingested documents. ${answer.content}`.trim();
      }
    } catch (e) {
      answer.content = e instanceof ApiError ? `Sorry, ${e.describe()}` : 'Sorry, the streamed answer was interrupted.';
    } finally {
      if (!answer.content) answer.content = 'No response';
      this.messages = [...this.messages];
      this.isLoading = false;
    }
  }

  openEvidence(message: Message, event: Event): void {
    this.opener = event.currentTarget as HTMLElement;
    this.inspected = message;
  }

  closeEvidence(): void {
    this.inspected = null;
    const opener = this.opener;
    this.opener = null;
    // Return focus to the button that opened the drawer (ADR-0010 §6).
    setTimeout(() => (opener && this.host.nativeElement.contains(opener) ? opener : null)?.focus());
  }

  handleKeyPress(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      this.sendMessage();
    }
  }
}
