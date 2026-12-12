import { Component, signal, ChangeDetectionStrategy } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Chat, Message, RagProblem } from './services/chat';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, CommonModule, FormsModule],
  templateUrl: './app.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './app.css'
})
export class App {
  protected readonly title = signal('Chat Interface');
  messages: Message[] = [];
  userInput: string = '';
  isLoading: boolean = false;
  private nextId = 0;

  constructor(private chatService: Chat) {}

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

    this.chatService.sendMessage(messageText).subscribe({
      next: (response) => {
        // NO_EVIDENCE is an abstention (no relevant documents), shown as such; it is not an error.
        const content = response.status === 'NO_EVIDENCE'
          ? `No matching information was found in the ingested documents. ${response.response || ''}`.trim()
          : response.response || 'No response';
        const assistantMessage: Message = {
          id: this.nextId++,
          role: 'assistant',
          content,
          timestamp: new Date()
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

  handleKeyPress(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      this.sendMessage();
    }
  }
}
