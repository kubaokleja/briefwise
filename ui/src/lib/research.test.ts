import { describe, expect, it } from 'vitest';
import type { ResearchAnswer, ResearchSource } from '../api/types';
import { highlightQuote, normaliseQuote, numberCitations, researchHref, whyQuestion } from './research';

const source = (id: string, type = 'FILING'): ResearchSource => ({
  id,
  type,
  sourceRef: `ref-${id}`,
  label: `Label ${id}`,
  text: `Text ${id}`,
  similarity: null,
  url: null,
});

const answer = (claims: { sourceIds: string[] }[], sources: ResearchSource[]): ResearchAnswer => ({
  id: 'a1',
  question: 'Why?',
  tickers: ['AAPL'],
  status: 'ANSWERED',
  text: '',
  aiGenerated: true,
  claims: claims.map((c, i) => ({ text: `Claim ${i}`, sourceIds: c.sourceIds, quote: 'q' })),
  sources,
  confidence: 'MEDIUM',
  refusalRule: null,
  fallback: false,
  dropped: [],
  model: 'claude-haiku-5-5',
  promptVersion: 'v1',
  createdAt: '2026-12-12T10:00:00Z',
});

describe('numberCitations', () => {
  it('numbers sources in order of first citation, once each, and counts the uncited ones', () => {
    const result = numberCitations(
      answer([{ sourceIds: ['F2', 'M1'] }, { sourceIds: ['M1', 'X9'] }, { sourceIds: ['N1'] }], [
        source('M1', 'MARKET_DATA'),
        source('N1', 'NEWS'),
        source('F1'),
        source('F2'),
      ]),
    );

    expect(result.cited.map((c) => `${c.number}:${c.source.id}`)).toEqual(['1:F2', '2:M1', '3:N1']);
    expect(result.uncited).toBe(1); // F1; X9 is not a supplied source and is skipped
  });
});

describe('highlightQuote', () => {
  it('marks the quote matched like the validator: case, typographic quotes, dashes and whitespace ignored', () => {
    const passage = 'Net sales fell 4%\nas “iPhone”  demand — in Greater China — weakened. Other text.';

    const { segments, found } = highlightQuote(passage, '"as "iphone" demand - in greater china - weakened."');

    expect(found).toBe(true);
    expect(segments).toEqual([
      { text: 'Net sales fell 4%\n', mark: false },
      { text: 'as “iPhone”  demand — in Greater China — weakened', mark: true },
      { text: '. Other text.', mark: false },
    ]);
  });

  it('returns the passage unmarked when the quote is in another source', () => {
    expect(highlightQuote('Some passage.', 'not here at all')).toEqual({
      segments: [{ text: 'Some passage.', mark: false }],
      found: false,
    });
  });

  it('keeps markup in the text as text (segments are rendered as text nodes, never HTML)', () => {
    const { segments } = highlightQuote('<img src=x onerror=alert(1)> revenue grew', 'revenue grew');
    expect(segments[0]).toEqual({ text: '<img src=x onerror=alert(1)> ', mark: false });
  });

  it('normalises a quote the way the backend does', () => {
    expect(normaliseQuote(' …“Revenue  rose”; ')).toBe('revenue rose');
  });
});

describe('entry points', () => {
  it('asks why a falling position is down and what moved a rising one, prefilled with the ticker', () => {
    expect(whyQuestion('AAPL', -2.1)).toBe('Why is AAPL down today?');
    expect(whyQuestion('AAPL', 0.4)).toBe('What moved AAPL today?');
    expect(researchHref('Why is AT&T down today?', 'T')).toBe('/research?q=Why+is+AT%26T+down+today%3F&ticker=T');
  });
});
