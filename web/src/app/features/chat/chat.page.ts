import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { AgentType, ChatStreamEvent, Citation } from '../../core/api/api.models';
import { ChatApi } from '../../core/api/chat.api';
import { errorMessage } from '../../core/api/http';
import { TranslatePipe } from '../../core/i18n/translate.pipe';
import { Segment, segments } from './answer-segments';

export interface ToolTrace {
  name: string;
  arguments: string;
}

export interface Turn {
  id: number;
  role: 'user' | 'assistant';
  text: string;
  agent?: AgentType;
  tools: ToolTrace[];
  citations: Citation[];
  streaming: boolean;
  error?: string;
}

@Component({
  selector: 'app-chat-page',
  imports: [FormsModule, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './chat.page.html',
  styleUrl: './chat.page.scss',
})
export class ChatPage {
  private readonly api = inject(ChatApi);
  private running?: Subscription;
  private nextId = 1;

  readonly draft = signal('');
  protected readonly turns = signal<Turn[]>([]);
  protected readonly conversationId = signal<string | null>(null);
  protected readonly busy = computed(() => this.turns().some((t) => t.streaming));
  protected readonly canSend = computed(() => !this.busy() && this.draft().trim().length > 0);

  constructor() {
    inject(DestroyRef).onDestroy(() => this.running?.unsubscribe());
  }

  send(): void {
    const message = this.draft().trim();
    if (!message || this.busy()) {
      return;
    }
    this.draft.set('');
    const answerId = this.nextId + 1;
    this.turns.update((turns) => [
      ...turns,
      {
        id: this.nextId++,
        role: 'user',
        text: message,
        tools: [],
        citations: [],
        streaming: false,
      },
      { id: this.nextId++, role: 'assistant', text: '', tools: [], citations: [], streaming: true },
    ]);
    this.running = this.api.stream(message, this.conversationId()).subscribe({
      next: (event) => this.apply(answerId, event),
      error: (err: unknown) => this.patch(answerId, { streaming: false, error: errorMessage(err) }),
      complete: () => this.patch(answerId, { streaming: false }),
    });
  }

  stop(): void {
    this.running?.unsubscribe();
    this.turns.update((turns) => turns.map((t) => (t.streaming ? { ...t, streaming: false } : t)));
  }

  newConversation(): void {
    this.stop();
    this.turns.set([]);
    this.conversationId.set(null);
  }

  protected segments(text: string): Segment[] {
    return segments(text);
  }

  protected isCite(s: Segment): s is { cite: number } {
    return 'cite' in s;
  }

  private apply(id: number, event: ChatStreamEvent): void {
    switch (event.type) {
      case 'meta':
        this.conversationId.set(event.conversationId);
        this.patch(id, { agent: event.agent });
        break;
      case 'token':
        this.update(id, (t) => ({ ...t, text: t.text + event.t }));
        break;
      case 'tool':
        this.update(id, (t) => ({
          ...t,
          tools: [...t.tools, { name: event.name, arguments: event.arguments }],
        }));
        break;
      case 'final':
        this.conversationId.set(event.conversationId);
        this.update(id, (t) => ({
          ...t,
          text: event.answer,
          agent: event.agent,
          citations: event.citations,
          // Tool events carry arguments; the final list only names. Keep both without duplicates.
          tools: [
            ...t.tools,
            ...event.tools
              .filter((name) => !t.tools.some((x) => x.name === name))
              .map((name) => ({ name, arguments: '' })),
          ],
          streaming: false,
        }));
        break;
      case 'error':
        this.patch(id, { streaming: false, error: event.message });
        break;
    }
  }

  private patch(id: number, change: Partial<Turn>): void {
    this.update(id, (t) => ({ ...t, ...change }));
  }

  private update(id: number, fn: (t: Turn) => Turn): void {
    this.turns.update((turns) => turns.map((t) => (t.id === id ? fn(t) : t)));
  }
}
