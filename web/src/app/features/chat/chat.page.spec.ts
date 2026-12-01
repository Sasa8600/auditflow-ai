import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { ChatStreamEvent } from '../../core/api/api.models';
import { ChatApi } from '../../core/api/chat.api';
import { I18n } from '../../core/i18n/i18n.service';
import { ChatPage } from './chat.page';

describe('ChatPage', () => {
  let stream: Subject<ChatStreamEvent>;
  const calls: [string, string | null][] = [];

  beforeEach(() => {
    calls.length = 0;
    TestBed.configureTestingModule({
      imports: [ChatPage],
      providers: [
        {
          provide: ChatApi,
          useValue: {
            stream: (message: string, id: string | null) => {
              calls.push([message, id]);
              stream = new Subject<ChatStreamEvent>();
              return stream;
            },
          },
        },
      ],
    });
    TestBed.inject(I18n).lang.set('en');
  });

  function setup() {
    const fixture = TestBed.createComponent(ChatPage);
    fixture.detectChanges();
    return { fixture, page: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }

  it('streams tokens, shows agent and tools, then citations and keeps the conversation', () => {
    const { fixture, page, el } = setup();
    page.draft.set('VAT of 2026/0042?');
    page.send();
    stream.next({ type: 'meta', conversationId: 'c-1', agent: 'DOCUMENT_QA' });
    stream.next({ type: 'tool', name: 'search_documents', arguments: '{query=2026/0042}' });
    stream.next({ type: 'token', t: 'VAT is ' });
    fixture.detectChanges();

    expect(el.querySelector('.user')?.textContent).toContain('VAT of 2026/0042?');
    expect(el.querySelector('[data-testid=agent]')?.textContent).toContain('Document Q&A');
    expect(el.querySelector('.tool')?.getAttribute('title')).toBe('{query=2026/0042}');
    expect(el.querySelector('.caret')).not.toBeNull();
    expect(el.querySelector('button.primary')?.textContent).toContain('Stop');

    stream.next({
      type: 'final',
      conversationId: 'c-1',
      agent: 'DOCUMENT_QA',
      answer: 'VAT is 178 EUR [1].',
      citations: [
        {
          index: 1,
          documentId: 'd',
          chunkIndex: 0,
          fileName: 'a.xml',
          snippet: 'IVA 178',
          score: 0.9,
          cited: true,
        },
      ],
      tools: ['search_documents'],
    });
    stream.complete();
    fixture.detectChanges();

    expect(el.querySelector('[data-testid=answer]')?.textContent).toContain('VAT is 178 EUR');
    expect(el.querySelector('a.cite')?.getAttribute('href')).toMatch(/^#src-\d+-1$/);
    expect(el.querySelector('.sources li.cited')?.textContent).toContain('a.xml');
    expect(el.querySelectorAll('.tool').length).toBe(1);
    expect(el.querySelector('.caret')).toBeNull();

    page.draft.set('and the total?');
    page.send();
    expect(calls[1]).toEqual(['and the total?', 'c-1']);
  });

  it('shows stream errors, can stop, and starts over', () => {
    const { fixture, page, el } = setup();
    page.draft.set('hi');
    page.send();
    stream.next({ type: 'error', message: 'model down' });
    fixture.detectChanges();
    expect(el.querySelector('.error')?.textContent).toContain('model down');

    page.draft.set('again');
    page.send();
    page.stop();
    expect(stream.observed).toBe(false);

    page.newConversation();
    fixture.detectChanges();
    expect(el.querySelectorAll('.bubble').length).toBe(0);
    expect(el.textContent).toContain('Try:');
  });
});
