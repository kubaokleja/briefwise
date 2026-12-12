import { describe, expect, it } from 'vitest';
import { createSseParser, type SseEvent } from './sse';

function parse(...chunks: string[]): SseEvent[] {
  const events: SseEvent[] = [];
  const parser = createSseParser((e) => events.push(e));
  chunks.forEach((c) => parser.push(c));
  return events;
}

describe('createSseParser', () => {
  it('dispatches named events at a blank line and defaults the name to message', () => {
    expect(parse('event: started\ndata: {"id":"a"}\n\ndata: plain\n\n')).toEqual([
      { event: 'started', data: '{"id":"a"}' },
      { event: 'message', data: 'plain' },
    ]);
  });

  it('reassembles events split anywhere across chunks, including inside a CRLF', () => {
    expect(parse('eve', 'nt: step\r', '\ndata: {"step":"RE', 'TRIEVING"}\r\n', '\r\n')).toEqual([
      { event: 'step', data: '{"step":"RETRIEVING"}' },
    ]);
  });

  it('joins multi-line data with newlines and drops only one space after the colon', () => {
    expect(parse('data: first\ndata:  second\ndata\n\n')).toEqual([{ event: 'message', data: 'first\n second\n' }]);
  });

  it('accepts CR line ends, ignores comments, id and events without data', () => {
    expect(parse(': keep-alive\rid: 7\revent: empty\r\revent: error\rdata: {"status":504}\r\r')).toEqual([
      { event: 'error', data: '{"status":504}' },
    ]);
  });

  it('discards an unfinished event when the stream ends', () => {
    expect(parse('event: answer\ndata: {"partial"')).toEqual([]);
  });
});
