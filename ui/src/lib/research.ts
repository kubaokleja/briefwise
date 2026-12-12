import type { ResearchAnswer, ResearchSource } from '../api/types';

// Pure helpers for the Research screen: citation numbers and the cited quote inside its passage. The passage and the
// quote are untrusted text (model output, filings, news): they are only ever split into text segments, never parsed or
// rendered as HTML.

export interface NumberedSource {
  /** [1], [2], ... in order of first citation. */
  number: number;
  source: ResearchSource;
}

/**
 * The cited sources, numbered in order of first citation across the claims (as in the news summary), and how many
 * supplied sources no kept claim cites. Ids a claim cites but the answer does not list are skipped (the validator drops
 * such claims, so this is defensive).
 */
export function numberCitations(answer: ResearchAnswer): { cited: NumberedSource[]; uncited: number } {
  const byId = new Map(answer.sources.map((s) => [s.id, s]));
  const cited: NumberedSource[] = [];
  for (const claim of answer.claims) {
    for (const id of claim.sourceIds) {
      const source = byId.get(id);
      if (source && !cited.some((c) => c.source.id === id)) {
        cited.push({ number: cited.length + 1, source });
      }
    }
  }
  return { cited, uncited: answer.sources.length - cited.length };
}

export interface Segment {
  text: string;
  mark: boolean;
}

const EDGE_CHARS = new Set([' ', '"', "'", '.', ',', ';', ':', '…', '-']);

/** One character as the backend's Grounding.normalise sees it (NFKC, lower case, plain quotes, dashes and spaces). */
function normaliseChar(c: string): string {
  return c
    .normalize('NFKC')
    .toLowerCase()
    .replace(/[‘’]/g, "'")
    .replace(/[“”]/g, '"')
    .replace(/[–—]/g, '-')
    .replace(/\s/g, ' ');
}

/** The normalised text with, for each of its characters, the index of the original character it came from. */
function normaliseWithMap(text: string): { normalised: string; origin: number[] } {
  let normalised = '';
  const origin: number[] = [];
  const chars = Array.from(text);
  let offset = 0;
  for (const c of chars) {
    for (const n of Array.from(normaliseChar(c))) {
      const space = /\s/.test(n);
      if (space && (normalised.length === 0 || normalised.endsWith(' '))) {
        continue; // collapse whitespace runs, drop leading whitespace
      }
      normalised += space ? ' ' : n;
      origin.push(offset);
    }
    offset += c.length;
  }
  return { normalised, origin };
}

/** The quote as the validator looks it up: normalised, whitespace collapsed, edge quotes/punctuation removed. */
export function normaliseQuote(quote: string): string {
  const { normalised } = normaliseWithMap(quote);
  let start = 0;
  let end = normalised.length;
  while (start < end && EDGE_CHARS.has(normalised.charAt(start))) start++;
  while (end > start && EDGE_CHARS.has(normalised.charAt(end - 1))) end--;
  return normalised.slice(start, end);
}

/**
 * The passage split around the first occurrence of the quote, matched the way the validator matched it (so a kept
 * claim's quote is always found in its source). `found` is false when the quote is not in this passage, e.g. a claim
 * citing two sources quotes only one of them.
 */
export function highlightQuote(passage: string, quote: string): { segments: Segment[]; found: boolean } {
  const needle = normaliseQuote(quote);
  const { normalised, origin } = normaliseWithMap(passage);
  const at = needle ? normalised.indexOf(needle) : -1;
  if (at === -1) {
    return { segments: [{ text: passage, mark: false }], found: false };
  }
  const start = origin[at] ?? 0;
  const lastOrigin = origin[at + needle.length - 1] ?? passage.length - 1;
  const end = lastOrigin + (Array.from(passage.slice(lastOrigin))[0]?.length ?? 1);
  const segments: Segment[] = [
    { text: passage.slice(0, start), mark: false },
    { text: passage.slice(start, end), mark: true },
    { text: passage.slice(end), mark: false },
  ].filter((s) => s.text.length > 0);
  return { segments, found: true };
}

const STEP_LABELS = {
  RETRIEVING: 'Searching filings and news',
  SOURCES_FOUND: 'Sources found',
  ANSWERING: 'Writing the answer',
  VALIDATING: 'Checking every claim against its sources',
  COMPLIANCE: 'Compliance check',
} as const;

/** The label of a progress step, for the RM. */
export function stepLabel(step: keyof typeof STEP_LABELS): string {
  return STEP_LABELS[step];
}

/** "Why is AAPL down today?" for a falling position, "What moved AAPL today?" otherwise. */
export function whyQuestion(ticker: string, changePercent?: number | null): string {
  return changePercent !== undefined && changePercent !== null && changePercent >= 0
    ? `What moved ${ticker} today?`
    : `Why is ${ticker} down today?`;
}

/** The Research screen, prefilled (not submitted: asking costs a model call, so the RM presses Ask). */
export function researchHref(question: string, ticker?: string): string {
  const params = new URLSearchParams({ q: question });
  if (ticker) {
    params.set('ticker', ticker);
  }
  return `/research?${params.toString()}`;
}
