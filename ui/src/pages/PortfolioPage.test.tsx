import { render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { describe, expect, it } from 'vitest';
import type { NewsSummary, PortfolioDailyMove } from '../api/types';
import { problem, stubApi } from '../test/stubApi';
import { PortfolioPage } from './PortfolioPage';

const ID = 'b0000000-0000-4000-8000-000000000002';
const BASE = `/api/portfolios/${ID}`;

const PORTFOLIO = {
  id: ID,
  clientId: 'c1',
  name: 'Core Balanced',
  riskProfile: 'BALANCED',
  positions: [
    { ticker: 'AAPL', quantity: 800, weight: 0.15 },
    { ticker: 'SPY', quantity: 500, weight: 0.3 },
  ],
};

const MOVE: PortfolioDailyMove = {
  portfolioId: ID,
  asOf: '2026-10-27',
  changePercent: 0.375,
  positions: [
    { ticker: 'AAPL', weight: 0.15, date: '2026-10-27', close: 102.5, changePercent: 2.5, contribution: 0.375 },
  ],
  unpriced: ['SPY'],
};

const SUMMARY: NewsSummary = {
  portfolioId: ID,
  summaryDate: '2026-10-28',
  generatedAt: '2026-10-28T05:10:00Z',
  points: [
    {
      text: 'AAPL: Apple reported revenue below estimates.',
      citations: [{ type: 'NEWS', sourceId: 'n1', locator: 'https://news.example.com/a', excerpt: 'Apple misses' }],
    },
  ],
  disclaimer: 'This is not investment advice.',
  aiGenerated: true,
  fallback: false,
  empty: false,
  model: 'claude-haiku-5-5',
  promptVersion: 'v1',
  violations: [],
};

const SOURCE = { modelName: 'garch', modelVersion: 'v1', dataThrough: '2026-10-27' };

const RISK_ROUTES = {
  [`/api/risk/portfolios/${ID}`]: () =>
    Response.json({ portfolioId: ID, riskProfile: 'BALANCED', var95Limit: 0.02, var95: 0.025, ...SOURCE }),
  '/api/risk/alerts': () =>
    Response.json({
      asOf: '2026-10-27',
      alerts: [
        {
          type: 'VOL_SPIKE',
          subjectType: 'INSTRUMENT',
          subject: 'AAPL',
          explanation: 'AAPL volatility is up.',
          ...SOURCE,
        },
      ],
    }),
  '/api/risk/forecasts': () =>
    Response.json({ asOf: '2026-10-27', forecasts: [{ ticker: 'AAPL', var95: 0.03, asOf: '2026-10-27', ...SOURCE }] }),
  '/api/risk/instruments/AAPL/volatility?days=120': () =>
    Response.json({
      ticker: 'AAPL',
      points: [{ date: '2026-10-27', realisedVol: 0.012, predictedVol: 0.018 }],
    }),
};

function renderPage(routes: Record<string, () => Response>) {
  stubApi({ [BASE]: () => Response.json(PORTFOLIO), ...RISK_ROUTES, ...routes });
  return render(
    <MemoryRouter initialEntries={[`/portfolios/${ID}`]}>
      <Routes>
        <Route path="/portfolios/:portfolioId" element={<PortfolioPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

const withSummary = (summary: () => Response) => ({
  [`${BASE}/daily-move`]: () => Response.json(MOVE),
  [`${BASE}/news/summary`]: summary,
});

describe('PortfolioPage', () => {
  it('shows the weighted daily move, its coverage and the unpriced positions', async () => {
    renderPage(withSummary(() => Response.json(SUMMARY)));

    expect(await screen.findByRole('heading', { name: 'Core Balanced' })).toBeInTheDocument();
    const section = screen.getByRole('region', { name: 'Positions and daily move' });
    expect(await within(section).findByText(/without a price/)).toHaveTextContent('1 position');
    expect(within(section).getByRole('row', { name: /AAPL/ })).toHaveTextContent('+2.50%');
    expect(within(section).getByRole('row', { name: /SPY/ })).toHaveTextContent('No price');
    // a rising position: the neutral question, prefilled on the Research screen
    expect(within(section).getByRole('link', { name: 'What moved AAPL today?' })).toHaveAttribute(
      'href',
      '/research?q=What+moved+AAPL+today%3F&ticker=AAPL',
    );
  });

  it('shows VaR against its limit, alerts, position risk and volatility, each with its source', async () => {
    renderPage(withSummary(() => Response.json(SUMMARY)));

    const risk = await screen.findByRole('region', { name: 'Portfolio Value at Risk' });
    expect(await within(risk).findByText('2.50%')).toBeInTheDocument();
    expect(within(risk).getByText(/above the 2\.00% limit/)).toBeInTheDocument();
    expect(within(risk).getByText(/garch v1 · data through 27 Oct 2026/)).toBeInTheDocument();

    const alerts = screen.getByRole('region', { name: 'Open risk alerts' });
    expect(await within(alerts).findByText('AAPL volatility is up.')).toBeInTheDocument();

    const heat = screen.getByRole('region', { name: /Position risk/ });
    expect(await within(heat).findByText('3.00%')).toBeInTheDocument();
    expect(within(heat).getByText('no forecast')).toBeInTheDocument(); // SPY

    const vol = screen.getByRole('region', { name: 'Volatility: forecast and realised' });
    expect(await within(vol).findByText(/Model forecast for the next day: 1\.80%/)).toBeInTheDocument();
  });

  it('says so when no risk run has happened and history is too short', async () => {
    renderPage({
      ...withSummary(() => Response.json(SUMMARY)),
      [`/api/risk/portfolios/${ID}`]: () =>
        Response.json({ portfolioId: ID, var95Limit: 0.02, var95: null, dataThrough: null }),
      '/api/risk/alerts': () => Response.json({ asOf: null, alerts: [] }),
      '/api/risk/forecasts': () => Response.json({ asOf: null, forecasts: [] }),
    });

    expect(await screen.findByText('Not enough price history')).toBeInTheDocument();
    expect(await screen.findByText('No risk run yet')).toBeInTheDocument();
    expect(await screen.findByText('No forecasts yet')).toBeInTheDocument();
  });

  it('shows the AI summary with its marker, numbered sources and the disclaimer', async () => {
    renderPage(withSummary(() => Response.json(SUMMARY)));

    const section = await screen.findByRole('region', { name: 'Daily news summary' });
    expect(await within(section).findByRole('note', { name: 'AI draft, not reviewed' })).toBeInTheDocument();
    expect(within(section).getByText('claude-haiku-5-5 · prompt v1')).toBeInTheDocument();
    expect(within(section).getByRole('link', { name: '[1]' })).toHaveAttribute('href', '#source-1');
    expect(within(section).getByRole('link', { name: 'Apple misses' })).toHaveAttribute(
      'href',
      'https://news.example.com/a',
    );
    expect(within(section).getByText('This is not investment advice.')).toBeInTheDocument();
  });

  it('marks a template summary as built without AI and shows open violations', async () => {
    const fallback: NewsSummary = {
      ...SUMMARY,
      aiGenerated: false,
      fallback: true,
      model: null,
      promptVersion: null,
      violations: [{ rule: 'NO_RECOMMENDATION', offendingText: 'buy now' }],
    };
    renderPage(withSummary(() => Response.json(fallback)));

    const section = await screen.findByRole('region', { name: 'Daily news summary' });
    expect(
      await within(section).findByRole('note', { name: 'Built from a template (AI unavailable)' }),
    ).toBeInTheDocument();
    expect(within(section).getByRole('alert')).toHaveTextContent('NO_RECOMMENDATION');
    expect(within(section).getByRole('alert')).toHaveTextContent('buy now');
  });

  it('shows "no summary yet" for a 404', async () => {
    renderPage(withSummary(() => problem(404, 'Not Found')));

    expect(await screen.findByText('No summary yet')).toBeInTheDocument();
  });

  it('shows an empty summary as "no relevant news"', async () => {
    renderPage(withSummary(() => Response.json({ ...SUMMARY, empty: true, aiGenerated: false, points: [] })));

    expect(await screen.findByText('No relevant news today')).toBeInTheDocument();
  });

  it('shows "not found" for an unknown portfolio', async () => {
    renderPage({ [BASE]: () => problem(404, 'Not Found') });

    expect(await screen.findByText('Portfolio not found')).toBeInTheDocument();
  });
});
