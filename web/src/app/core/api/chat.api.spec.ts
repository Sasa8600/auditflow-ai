import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ChatStreamEvent } from './api.models';
import { ChatApi } from './chat.api';

describe('ChatApi', () => {
  let api: ChatApi;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(ChatApi);
    backend = TestBed.inject(HttpTestingController);
  });

  it('turns streamed SSE chunks into typed chat events', () => {
    const events: ChatStreamEvent[] = [];
    let completed = false;
    api.stream('VAT of 2026/0042?', 'c-1').subscribe({
      next: (e) => events.push(e),
      complete: () => (completed = true),
    });

    const req = backend.expectOne('/api/v1/chat');
    expect(req.request.body).toEqual({ conversationId: 'c-1', message: 'VAT of 2026/0042?' });
    expect(req.request.headers.get('Accept')).toBe('text/event-stream');

    const part1 = 'event:meta\ndata:{"conversationId":"c-1","agent":"DOCUMENT_QA"}\n\nevent:tok';
    const part2 =
      part1 +
      'en\ndata:{"t":"VAT is "}\n\nevent:tool\ndata:{"name":"search_documents","arguments":"q"}\n\n';
    req.event({ type: HttpEventType.DownloadProgress, loaded: part1.length, partialText: part1 });
    expect(events.map((e) => e.type)).toEqual(['meta']);
    req.event({ type: HttpEventType.DownloadProgress, loaded: part2.length, partialText: part2 });
    const body =
      part2 +
      'event:final\ndata:{"conversationId":"c-1","agent":"DOCUMENT_QA","answer":"VAT is 178 [1]","citations":[],"tools":["search_documents"]}';
    req.flush(body);

    expect(events.map((e) => e.type)).toEqual(['meta', 'token', 'tool', 'final']);
    expect(events[1]).toEqual({ type: 'token', t: 'VAT is ' });
    expect(completed).toBe(true);
  });

  it('starts a new conversation without an id and reads history', () => {
    api.stream('hi', null).subscribe();
    expect(backend.expectOne('/api/v1/chat').request.body).toEqual({ message: 'hi' });

    let count = 0;
    api.history('c 1').subscribe((m) => (count = m.length));
    backend.expectOne('/api/v1/conversations/c%201').flush([{ type: 'USER', content: 'hi' }]);
    expect(count).toBe(1);
  });
});
