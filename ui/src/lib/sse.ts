// A Server-Sent Events parser for streams read with fetch (ADR 0007): EventSource cannot POST a body or set the
// X-Correlation-ID header. Follows the WHATWG "event stream interpretation" rules: lines end in CRLF, LF or CR (a CRLF
// may be split across two chunks), `data` lines of one event are joined with "\n", one space after the colon is
// dropped, lines starting with ":" are comments, an event is dispatched at a blank line and only if it has data, and
// an unfinished event at the end of the stream is discarded.

export interface SseEvent {
  /** The `event` field; "message" when the event has none. */
  event: string;
  data: string;
}

export interface SseParser {
  /** Feeds decoded text, in whatever pieces the network delivers. */
  push(chunk: string): void;
}

export function createSseParser(onEvent: (event: SseEvent) => void): SseParser {
  let buffer = '';
  let skipLeadingLf = false; // the previous chunk ended in CR: a LF at the start of this one ends the same line
  let eventName = '';
  let data: string[] = [];

  const dispatch = () => {
    if (data.length > 0) {
      onEvent({ event: eventName || 'message', data: data.join('\n') });
    }
    eventName = '';
    data = [];
  };

  const line = (text: string) => {
    if (text === '') {
      dispatch();
      return;
    }
    if (text.startsWith(':')) {
      return;
    }
    const colon = text.indexOf(':');
    const field = colon === -1 ? text : text.slice(0, colon);
    let value = colon === -1 ? '' : text.slice(colon + 1);
    if (value.startsWith(' ')) {
      value = value.slice(1);
    }
    if (field === 'event') {
      eventName = value;
    } else if (field === 'data') {
      data.push(value);
    }
    // `id` and `retry` matter only for EventSource reconnection, which a POST stream does not do.
  };

  return {
    push(chunk: string) {
      if (skipLeadingLf && chunk.startsWith('\n')) {
        chunk = chunk.slice(1);
      }
      skipLeadingLf = false;
      buffer += chunk;
      let start = 0;
      for (let i = 0; i < buffer.length; i++) {
        const c = buffer[i];
        if (c !== '\n' && c !== '\r') {
          continue;
        }
        line(buffer.slice(start, i));
        if (c === '\r') {
          if (i + 1 < buffer.length) {
            if (buffer[i + 1] === '\n') {
              i++;
            }
          } else {
            skipLeadingLf = true;
          }
        }
        start = i + 1;
      }
      buffer = buffer.slice(start);
    },
  };
}
