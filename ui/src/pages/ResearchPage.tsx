import { useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router';
import type { ResearchAnswer, ResearchClaim, ResearchSource, StreamStep } from '../api/types';
import { useResearchStream } from '../api/useResearchStream';
import { AiMarker } from '../components/AiMarker';
import { ErrorPanel } from '../components/States';
import { formatDateTime } from '../lib/format';
import { safeHref } from '../lib/links';
import { highlightQuote, numberCitations, stepLabel, type NumberedSource } from '../lib/research';

const MAX_QUESTION = 1000;

/**
 * Research (M2): ask "why is X down?", watch the progress steps, read a cited answer built only from the supplied
 * filing passages, news and price move (ADR 0038, 0039). Every number in brackets opens its source with the quoted
 * words highlighted. Model output and source text are rendered as text only.
 */
export function ResearchPage() {
  const [params] = useSearchParams();
  const [question, setQuestion] = useState(params.get('q') ?? '');
  const [ticker, setTicker] = useState(params.get('ticker') ?? '');
  const { state, ask, stop } = useResearchStream();
  const streaming = state.phase === 'streaming';

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (question.trim() && !streaming) {
      ask({ question: question.trim(), ticker: ticker.trim() ? ticker.trim().toUpperCase() : null });
    }
  };

  return (
    <div className="max-w-6xl space-y-6">
      <div>
        <h1 className="text-xl font-semibold">Research</h1>
        <p className="text-sm text-muted">
          Answers come only from SEC filings, recent news and the latest price move, each claim with its source. No
          forecasts, no recommendations.
        </p>
      </div>

      <form onSubmit={submit} className="space-y-3 rounded border border-line bg-surface-1 p-4" aria-label="Ask">
        <label className="block text-sm">
          <span className="text-muted">Question</span>
          <textarea
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            maxLength={MAX_QUESTION}
            rows={2}
            placeholder="Why is AAPL down today?"
            className="mt-1 block w-full rounded border border-line bg-surface-2 px-3 py-2 text-text"
          />
        </label>
        <div className="flex flex-wrap items-end gap-3">
          <label className="block text-sm">
            <span className="text-muted">Company (optional)</span>
            <input
              value={ticker}
              onChange={(e) => setTicker(e.target.value)}
              maxLength={10}
              placeholder="Ticker, e.g. AAPL"
              className="mt-1 block w-40 rounded border border-line bg-surface-2 px-3 py-1.5 font-mono uppercase text-text"
            />
          </label>
          <button
            type="submit"
            disabled={streaming || !question.trim()}
            className="rounded bg-accent px-4 py-1.5 text-sm font-medium text-surface-0 disabled:opacity-50"
          >
            Ask
          </button>
          {streaming && (
            <button
              type="button"
              onClick={stop}
              className="rounded border border-line px-4 py-1.5 text-sm text-text hover:bg-surface-3"
            >
              Stop
            </button>
          )}
          <span className="ml-auto text-xs text-muted">
            {question.length}/{MAX_QUESTION}
          </span>
        </div>
      </form>

      {state.phase !== 'idle' && <Progress steps={state.steps} streaming={streaming} />}
      {state.phase === 'stopped' && (
        <p role="status" className="text-sm text-muted">
          Stopped. The server still finishes the answer and stores it for the audit trail.
        </p>
      )}
      {state.phase === 'failed' && (
        <div className="space-y-2">
          {state.error.status === 429 && (
            <p className="text-sm text-warning">
              The daily AI budget for research is used up. It resets at midnight UTC.
            </p>
          )}
          <ErrorPanel error={state.error} />
        </div>
      )}
      {state.phase === 'answered' && <Answer answer={state.answer} />}
    </div>
  );
}

function Progress({ steps, streaming }: { steps: StreamStep[]; streaming: boolean }) {
  return (
    <ol aria-label="Progress" className="space-y-1 text-sm">
      {steps.map((s) => (
        <li key={s.step} className="flex gap-2">
          <span aria-hidden="true" className="text-up">
            ✓
          </span>
          <span>{stepLabel(s.step)}</span>
          {s.step === 'SOURCES_FOUND' && <span className="text-muted">({sourceCounts(s)})</span>}
          <span className="font-mono text-xs text-muted">{(s.elapsedMs / 1000).toFixed(1)} s</span>
        </li>
      ))}
      {streaming && (
        <li role="status" className="animate-pulse text-muted">
          Working…
        </li>
      )}
    </ol>
  );
}

function sourceCounts(s: StreamStep): string {
  const parts = [`${s.filings ?? 0} filing passages`, `${s.news ?? 0} news`];
  if (s.move) {
    parts.push('price move');
  }
  return parts.join(', ');
}

interface Selection {
  numbered: NumberedSource;
  quote?: string;
}

function Answer({ answer }: { answer: ResearchAnswer }) {
  const { cited, uncited } = numberCitations(answer);
  const [selection, setSelection] = useState<Selection | null>(null);
  const numberOf = (id: string) => cited.find((c) => c.source.id === id);

  return (
    <div className={selection ? 'grid gap-6 lg:grid-cols-[minmax(0,1fr)_24rem]' : ''}>
      <section aria-label="Answer" className="space-y-4 rounded border border-line bg-surface-1 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          {answer.aiGenerated ? (
            <AiMarker
              state={answer.fallback ? { kind: 'fallback' } : { kind: 'draft' }}
              model={answer.model}
              promptVersion={answer.promptVersion}
              sourcesHref={cited.length > 0 ? '#research-sources' : undefined}
            />
          ) : (
            <span className="text-xs text-muted">No model was called</span>
          )}
          <span className="flex items-center gap-3 text-xs text-muted">
            {answer.confidence && <Confidence level={answer.confidence} />}
            <span>{formatDateTime(answer.createdAt)}</span>
          </span>
        </div>

        {answer.status === 'ANSWERED' && (
          <ul className="list-disc space-y-2 pl-5 text-sm">
            {answer.claims.map((claim, i) => (
              <li key={i}>
                {claim.text}{' '}
                {claim.sourceIds.map((id) => {
                  const n = numberOf(id);
                  return n ? (
                    <CitationButton key={id} n={n} claim={claim} onSelect={setSelection} />
                  ) : null;
                })}
              </li>
            ))}
          </ul>
        )}
        {answer.status === 'NO_ANSWER' && (
          <div className="rounded border border-dashed border-line px-4 py-4 text-sm">
            <p className="font-medium">I don&apos;t know</p>
            <p className="mt-1 text-muted">{answer.text}</p>
          </div>
        )}
        {answer.status === 'REFUSED' && (
          <div role="alert" className="rounded border border-warning/40 bg-warning/10 px-4 py-3 text-sm">
            <p className="font-medium text-warning">
              <span aria-hidden="true">▲ </span>Not answered
            </p>
            <p className="mt-1 text-text">{answer.text}</p>
            {answer.refusalRule && (
              <p className="mt-1 text-xs text-muted">
                Rule: <span className="font-mono">{answer.refusalRule}</span>
              </p>
            )}
          </div>
        )}

        {answer.dropped.length > 0 && (
          <details className="text-xs">
            <summary className="cursor-pointer text-muted">
              {answer.dropped.length} {answer.dropped.length === 1 ? 'claim' : 'claims'} removed: not supported by
              the cited sources
            </summary>
            <ul className="mt-2 space-y-1">
              {answer.dropped.map((d, i) => (
                <li key={i}>
                  <span className="line-through">{d.text}</span>{' '}
                  <span className="font-mono text-muted">{d.reason}</span>
                </li>
              ))}
            </ul>
          </details>
        )}

        {cited.length > 0 && (
          <div id="research-sources">
            <h2 className="text-xs font-medium text-muted">Sources</h2>
            <ol className="mt-1 space-y-0.5 text-xs">
              {cited.map((c) => (
                <li key={c.source.id}>
                  <button
                    type="button"
                    onClick={() => setSelection({ numbered: c })}
                    className="text-left hover:text-accent hover:underline"
                  >
                    <span className="font-mono text-muted">[{c.number}]</span> {c.source.label}
                  </button>
                </li>
              ))}
            </ol>
            {uncited > 0 && (
              <p className="mt-1 text-xs text-muted">
                {uncited} more {uncited === 1 ? 'source was' : 'sources were'} supplied but not cited.
              </p>
            )}
          </div>
        )}
        <p className="border-t border-line pt-3 font-mono text-xs text-muted">Answer {answer.id}</p>
      </section>

      {selection && <CitationPanel selection={selection} onClose={() => setSelection(null)} />}
    </div>
  );
}

function CitationButton({
  n,
  claim,
  onSelect,
}: {
  n: NumberedSource;
  claim: ResearchClaim;
  onSelect: (s: Selection) => void;
}) {
  return (
    <button
      type="button"
      onClick={() => onSelect({ numbered: n, quote: claim.quote })}
      aria-label={`Source ${n.number}: ${n.source.label}`}
      className="font-mono text-xs text-accent hover:underline"
    >
      [{n.number}]
    </button>
  );
}

function Confidence({ level }: { level: NonNullable<ResearchAnswer['confidence']> }) {
  const tone = level === 'HIGH' ? 'text-up' : level === 'LOW' ? 'text-warning' : 'text-text';
  return (
    <span>
      Confidence <span className={`font-medium ${tone}`}>{level.charAt(0) + level.slice(1).toLowerCase()}</span>
    </span>
  );
}

const TYPE_LABELS: Record<string, string> = { FILING: 'SEC filing', NEWS: 'News', MARKET_DATA: 'Price move' };

/** One source with the cited quote highlighted; links only to http(s) URLs (the URL is untrusted data). */
function CitationPanel({ selection, onClose }: { selection: Selection; onClose: () => void }) {
  const { number, source } = selection.numbered;
  const { segments, found } = selection.quote
    ? highlightQuote(source.text, selection.quote)
    : { segments: [{ text: source.text, mark: false }], found: true };
  const href = safeHref(source.url);
  return (
    <aside aria-label={`Source ${number}`} className="space-y-3 rounded border border-line bg-surface-1 p-4 text-sm">
      <div className="flex items-start justify-between gap-2">
        <div>
          <p className="text-xs text-muted">
            [{number}] {TYPE_LABELS[source.type] ?? source.type}
            {source.similarity !== null && <> · similarity {source.similarity.toFixed(2)}</>}
          </p>
          <h2 className="font-medium">{source.label}</h2>
        </div>
        <button type="button" onClick={onClose} aria-label="Close source" className="text-muted hover:text-text">
          ✕
        </button>
      </div>
      {href && <SourceLink href={href} source={source} />}
      <p className="whitespace-pre-wrap leading-relaxed">
        {segments.map((s, i) =>
          s.mark ? (
            <mark key={i} className="rounded bg-accent/25 text-text">
              {s.text}
            </mark>
          ) : (
            <span key={i}>{s.text}</span>
          ),
        )}
      </p>
      {!found && <p className="text-xs text-muted">The quoted words are in another cited source of this claim.</p>}
    </aside>
  );
}

function SourceLink({ href, source }: { href: string; source: ResearchSource }) {
  return (
    <a href={href} target="_blank" rel="noopener noreferrer" className="text-xs text-accent hover:underline">
      {source.type === 'FILING' ? 'Open the filing on SEC EDGAR' : 'Open the article'}
    </a>
  );
}
