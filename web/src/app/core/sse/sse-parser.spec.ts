import { SseParser } from './sse-parser';

describe('SseParser', () => {
  it('parses named events with or without a space after the colon', () => {
    const parser = new SseParser();
    const events = parser.push('event:meta\ndata:{"a":1}\n\nevent: token\ndata: {"t":"Ciao"}\n\n');
    expect(events).toEqual([
      { event: 'meta', data: '{"a":1}' },
      { event: 'token', data: '{"t":"Ciao"}' },
    ]);
  });

  it('keeps an incomplete event until the rest arrives, across CRLF chunks', () => {
    const parser = new SseParser();
    expect(parser.push('event:final\r\ndata:{"answer":')).toEqual([]);
    expect(parser.push('"ok"}\r\n\r\n')).toEqual([{ event: 'final', data: '{"answer":"ok"}' }]);
  });

  it('joins multi-line data, defaults the name and skips comments and empty events', () => {
    const parser = new SseParser();
    const events = parser.push(': keep-alive\n\ndata:line 1\ndata:line 2\n\nevent:ping\n\n');
    expect(events).toEqual([{ event: 'message', data: 'line 1\nline 2' }]);
  });
});
