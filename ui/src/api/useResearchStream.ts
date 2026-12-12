import { useCallback, useEffect, useRef, useState } from 'react';
import { createSseParser } from '../lib/sse';
import { ApiError, apiStream } from './client';
import type { AskBody, ResearchAnswer, StreamError, StreamStarted, StreamStep } from './types';

export const ASK_STREAM_PATH = '/api/research/answers/stream';

/**
 * One research question at a time (ADR 0039): `started` (the answer id), `step` events, then exactly one `answer` or
 * `error`. Stopping aborts the request; the server still finishes and stores the answer.
 */
export type ResearchStream =
  | { phase: 'idle' }
  | { phase: 'streaming'; answerId?: string; steps: StreamStep[] }
  | { phase: 'answered'; answerId?: string; steps: StreamStep[]; answer: ResearchAnswer }
  | { phase: 'failed'; answerId?: string; steps: StreamStep[]; error: ApiError }
  | { phase: 'stopped'; answerId?: string; steps: StreamStep[] };

export function useResearchStream(): {
  state: ResearchStream;
  ask: (body: AskBody) => void;
  stop: () => void;
} {
  const [state, setState] = useState<ResearchStream>({ phase: 'idle' });
  const controller = useRef<AbortController | null>(null);

  useEffect(() => () => controller.current?.abort(), []);

  const ask = useCallback((body: AskBody) => {
    controller.current?.abort();
    const current = new AbortController();
    controller.current = current;
    let answerId: string | undefined;
    let steps: StreamStep[] = [];
    let finished = false;
    const update = (next: ResearchStream) => {
      if (!current.signal.aborted) {
        setState(next);
      }
    };
    update({ phase: 'streaming', steps });

    const parser = createSseParser(({ event, data }) => {
      if (finished) {
        return;
      }
      if (event === 'started') {
        answerId = (JSON.parse(data) as StreamStarted).id;
        update({ phase: 'streaming', answerId, steps });
      } else if (event === 'step') {
        steps = [...steps, JSON.parse(data) as StreamStep];
        update({ phase: 'streaming', answerId, steps });
      } else if (event === 'answer') {
        finished = true;
        update({ phase: 'answered', answerId, steps, answer: JSON.parse(data) as ResearchAnswer });
      } else if (event === 'error') {
        finished = true;
        const e = JSON.parse(data) as StreamError;
        update({ phase: 'failed', answerId, steps, error: new ApiError(e.status, e.title, e.detail, e.correlationId) });
      }
    });

    apiStream(ASK_STREAM_PATH, body, (chunk) => parser.push(chunk), current.signal).then(
      (correlationId) => {
        if (!finished) {
          update({
            phase: 'failed',
            answerId,
            steps,
            error: new ApiError(0, 'The answer stream ended early', 'No answer or error was received.', correlationId),
          });
        }
      },
      (error: unknown) => {
        if (current.signal.aborted) {
          return;
        }
        update({
          phase: 'failed',
          answerId,
          steps,
          error: error instanceof ApiError ? error : new ApiError(0, 'Unexpected error', String(error), 'n/a'),
        });
      },
    );
  }, []);

  const stop = useCallback(() => {
    const current = controller.current;
    if (!current || current.signal.aborted) {
      return;
    }
    current.abort();
    setState((s) => (s.phase === 'streaming' ? { phase: 'stopped', answerId: s.answerId, steps: s.steps } : s));
  }, []);

  return { state, ask, stop };
}
