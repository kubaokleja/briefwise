import { fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import type { ResearchAnswer } from '../api/types';
import { problem, stubApi } from '../test/stubApi';
import { ResearchPage } from './ResearchPage';

const STREAM = 'POST /api/research/answers/stream';

function sse(chunks: string[], close = true): Response {
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      const encoder = new TextEncoder();
      chunks.forEach((c) => controller.enqueue(encoder.encode(c)));
      if (close) {
        controller.close();
      }
    },
  });
  return new Response(body, { headers: { 'Content-Type': 'text/event-stream', 'X-Correlation-ID': 'ref-9' } });
}

const event = (name: string, data: unknown) => `event: ${name}\ndata: ${JSON.stringify(data)}\n\n`;

const ANSWER: ResearchAnswer = {
  id: 'a0000000-0000-4000-8000-000000000001',
  question: 'Why is AAPL down today?',
  tickers: ['AAPL'],
  status: 'ANSWERED',
  text: 'Apple fell. [M1]',
  aiGenerated: true,
  claims: [
    { text: 'AAPL closed 2.31% lower.', sourceIds: ['M1'], quote: 'down 4.48 (2.31%)' },
    {
      text: 'Apple named supply concentration in Asia as a risk.',
      sourceIds: ['F1'],
      quote: 'manufactured mainly in Asia',
    },
  ],
  sources: [
    {
      id: 'M1',
      type: 'MARKET_DATA',
      sourceRef: 'AAPL:2026-12-11',
      label: 'AAPL daily close 2026-12-11',
      text: 'AAPL closed at 189.50 on 2026-12-11, down 4.48 (2.31%) from the previous close of 193.98.',
      similarity: null,
      url: null,
    },
    {
      id: 'F1',
      type: 'FILING',
      sourceRef: 'c1',
      label: 'AAPL 10-K 2026-10-31, 1A Risk Factors',
      text: "The Company's products are manufactured mainly in Asia by outsourcing partners.",
      similarity: 0.74,
      url: 'https://www.sec.gov/Archives/edgar/data/320193/a.htm',
    },
    {
      id: 'N1',
      type: 'NEWS',
      sourceRef: 'n1',
      label: 'Reuters 2026-12-11: Apple slips',
      text: 'Apple slips',
      similarity: null,
      url: 'javascript:alert(1)',
    },
  ],
  confidence: 'MEDIUM',
  refusalRule: null,
  fallback: false,
  dropped: [
    { text: 'Sales fell 12%.', sourceIds: ['F1'], quote: 'x', reason: 'UNGROUNDED_NUMBER', detail: '12' },
  ],
  model: 'claude-haiku-5-5',
  promptVersion: 'v1',
  createdAt: '2026-12-12T10:00:00Z',
};

function renderAt(url = '/research') {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <ResearchPage />
    </MemoryRouter>,
  );
}

const ask = () => fireEvent.click(screen.getByRole('button', { name: 'Ask' }));

describe('ResearchPage', () => {
  it('prefills from the link, streams the steps and shows the cited answer with the AI marker', async () => {
    const fetch = stubApi({
      [STREAM]: () =>
        sse([
          event('started', { id: ANSWER.id, correlationId: 'ref-9' }),
          event('step', { step: 'RETRIEVING', elapsedMs: 120, filings: null, news: null, move: null, correlationId: 'ref-9' }),
          // split mid-event, as the network may deliver it
          'event: step\ndata: {"step":"SOURCES_FOUND","elapsedMs":900,"filings":5,"news":1,"move":true,',
          '"correlationId":"ref-9"}\n\n',
          event('answer', ANSWER),
        ]),
    });
    renderAt('/research?q=Why+is+AAPL+down+today%3F&ticker=AAPL');

    expect(screen.getByLabelText('Question')).toHaveValue('Why is AAPL down today?');
    expect(fetch).not.toHaveBeenCalled(); // a link prefills; asking is the RM's decision
    ask();

    expect(await screen.findByText('AAPL closed 2.31% lower.')).toBeInTheDocument();
    const progress = screen.getByRole('list', { name: 'Progress' });
    expect(within(progress).getByText('Sources found')).toBeInTheDocument();
    expect(within(progress).getByText('(5 filing passages, 1 news, price move)')).toBeInTheDocument();
    expect(screen.getByRole('note', { name: 'AI draft, not reviewed' })).toBeInTheDocument();
    expect(screen.getByText('Medium')).toBeInTheDocument();
    expect(screen.getByText('1 more source was supplied but not cited.')).toBeInTheDocument();
    expect(screen.getByText('UNGROUNDED_NUMBER')).toBeInTheDocument();

    const [, init] = fetch.mock.calls[0]!;
    expect(JSON.parse(String(init?.body))).toEqual({ question: 'Why is AAPL down today?', ticker: 'AAPL' });
    expect(new Headers(init?.headers).get('Accept')).toBe('text/event-stream');
  });

  it('opens a citation with its quote highlighted and links only http(s) sources', async () => {
    stubApi({ [STREAM]: () => sse([event('answer', ANSWER)]) });
    renderAt('/research?q=Why');
    ask();

    fireEvent.click(await screen.findByRole('button', { name: 'Source 2: AAPL 10-K 2026-10-31, 1A Risk Factors' }));

    const panel = screen.getByRole('complementary', { name: 'Source 2' });
    expect(within(panel).getByText('manufactured mainly in Asia').tagName).toBe('MARK');
    expect(within(panel).getByRole('link', { name: 'Open the filing on SEC EDGAR' })).toHaveAttribute(
      'href',
      'https://www.sec.gov/Archives/edgar/data/320193/a.htm',
    );

    fireEvent.click(within(panel).getByRole('button', { name: 'Close source' }));
    expect(screen.queryByRole('complementary')).not.toBeInTheDocument();
  });

  it('shows "I don\'t know" when the sources do not support an answer', async () => {
    const none: ResearchAnswer = {
      ...ANSWER,
      status: 'NO_ANSWER',
      text: "I don't know: the available sources do not support an answer.",
      claims: [],
      dropped: [],
      confidence: null,
    };
    stubApi({ [STREAM]: () => sse([event('answer', none)]) });
    renderAt('/research?q=Why');
    ask();

    expect(await screen.findByText("I don't know")).toBeInTheDocument();
    expect(screen.queryByText('Sources')).not.toBeInTheDocument();
  });

  it('shows a refusal with its rule and no AI marker when no model was called', async () => {
    const refused: ResearchAnswer = {
      ...ANSWER,
      status: 'REFUSED',
      text: 'This question cannot be answered.',
      claims: [],
      sources: [],
      dropped: [],
      aiGenerated: false,
      confidence: null,
      refusalRule: 'NO_FORECAST',
      model: null,
      promptVersion: null,
    };
    stubApi({ [STREAM]: () => sse([event('answer', refused)]) });
    renderAt('/research?q=Will+it+recover');
    ask();

    expect(await screen.findByRole('alert')).toHaveTextContent('NO_FORECAST');
    expect(screen.queryByRole('note')).not.toBeInTheDocument();
  });

  it('explains a used-up budget (429 before the stream) with the reference', async () => {
    stubApi({ [STREAM]: () => problem(429, 'Daily budget exceeded', 'research-answer', 'ref-429') });
    renderAt('/research?q=Why');
    ask();

    expect(await screen.findByText(/daily AI budget for research is used up/)).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('ref-429');
  });

  it('shows an error event from inside the stream with its correlation ID', async () => {
    stubApi({
      [STREAM]: () =>
        sse([
          event('started', { id: ANSWER.id, correlationId: 'ref-9' }),
          event('error', { status: 504, title: 'Answer timed out', detail: 'Still stored.', feature: null, correlationId: 'ref-9' }),
        ]),
    });
    renderAt('/research?q=Why');
    ask();

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Answer timed out');
    expect(alert).toHaveTextContent('ref-9');
    expect(alert).toHaveTextContent('HTTP 504');
  });

  it('reports a stream that ends without an answer', async () => {
    stubApi({ [STREAM]: () => sse([event('started', { id: ANSWER.id, correlationId: 'ref-9' })]) });
    renderAt('/research?q=Why');
    ask();

    expect(await screen.findByRole('alert')).toHaveTextContent('The answer stream ended early');
  });

  it('stops a running answer by aborting the request', async () => {
    const fetch = stubApi({ [STREAM]: () => sse([event('started', { id: ANSWER.id, correlationId: 'ref-9' })], false) });
    renderAt('/research?q=Why');
    ask();

    fireEvent.click(await screen.findByRole('button', { name: 'Stop' }));

    expect(await screen.findByText(/Stopped\. The server still finishes/)).toBeInTheDocument();
    expect(fetch.mock.calls[0]![1]?.signal?.aborted).toBe(true);
    expect(screen.getByRole('button', { name: 'Ask' })).toBeEnabled();
  });
});
