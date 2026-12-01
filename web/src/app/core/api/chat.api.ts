import { HttpClient, HttpEvent, HttpEventType } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, concatMap, from } from 'rxjs';
import { ChatMessage, ChatStreamEvent } from './api.models';
import { SseParser } from '../sse/sse-parser';

const EVENT_TYPES = new Set(['meta', 'token', 'tool', 'final', 'error']);

@Injectable({ providedIn: 'root' })
export class ChatApi {
  private readonly http = inject(HttpClient);

  /**
   * Streams {@code POST /api/v1/chat}. HttpClient (with {@code withFetch()}) reports download
   * progress with the partial body, which we feed to an incremental SSE parser. Unsubscribing
   * aborts the request, so "Stop" really stops the model on the server.
   */
  stream(message: string, conversationId: string | null): Observable<ChatStreamEvent> {
    const parser = new SseParser();
    let seen = 0;
    const take = (text: string | undefined) => {
      const all = text ?? '';
      const chunk = all.slice(seen);
      seen = all.length;
      return parser.push(chunk);
    };
    return this.http
      .post('/api/v1/chat', conversationId ? { conversationId, message } : { message }, {
        observe: 'events',
        reportProgress: true,
        responseType: 'text',
        headers: { Accept: 'text/event-stream' },
      })
      .pipe(
        concatMap((event: HttpEvent<string>) => {
          if (event.type === HttpEventType.DownloadProgress) {
            return from(toChatEvents(take(event.partialText)));
          }
          if (event.type === HttpEventType.Response) {
            return from(toChatEvents(take((event.body ?? '') + '\n\n')));
          }
          return from([]);
        }),
      );
  }

  history(conversationId: string): Observable<ChatMessage[]> {
    return this.http.get<ChatMessage[]>(
      `/api/v1/conversations/${encodeURIComponent(conversationId)}`,
    );
  }
}

function toChatEvents(events: { event: string; data: string }[]): ChatStreamEvent[] {
  return events
    .filter((e) => EVENT_TYPES.has(e.event))
    .map((e) => ({ type: e.event, ...JSON.parse(e.data) }) as ChatStreamEvent);
}
