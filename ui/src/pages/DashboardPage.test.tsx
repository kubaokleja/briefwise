import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { problem, stubApi } from '../test/stubApi';
import { DashboardPage } from './DashboardPage';

const ID = 'p1';
const PORTFOLIO = { id: ID, clientId: 'c1', name: 'Core Balanced', riskProfile: 'BALANCED', positions: [] };
const ALERTS = {
  asOf: '2026-10-27',
  alerts: [{ type: 'PORTFOLIO_VAR_LIMIT', subjectType: 'PORTFOLIO', subject: ID }],
};
const MOVE = { portfolioId: ID, asOf: '2026-10-27', changePercent: -0.42, positions: [], unpriced: [] };

function renderPage() {
  return render(
    <MemoryRouter>
      <DashboardPage />
    </MemoryRouter>,
  );
}

describe('DashboardPage', () => {
  it('shows a tile per portfolio with the daily move and the relevant news count', async () => {
    stubApi({
      '/api/portfolios': () => Response.json([PORTFOLIO]),
      [`/api/portfolios/${ID}/daily-move`]: () => Response.json(MOVE),
      [`/api/portfolios/${ID}/news/relevant`]: () => Response.json([{ id: 'n1' }, { id: 'n2' }]),
      '/api/risk/alerts': () => Response.json(ALERTS),
    });

    renderPage();

    const tile = await screen.findByRole('article', { name: 'Core Balanced' });
    expect(within(tile).getByRole('link', { name: 'Core Balanced' })).toHaveAttribute('href', `/portfolios/${ID}`);
    expect(await within(tile).findByText(/-0\.42%/)).toBeInTheDocument();
    expect(await within(tile).findByRole('link', { name: '2' })).toHaveAttribute('href', `/news?portfolio=${ID}`);
    expect(await within(tile).findByRole('link', { name: '1' })).toHaveAttribute('href', `/portfolios/${ID}`);
  });

  it('keeps a tile usable when one of its numbers fails', async () => {
    stubApi({
      '/api/portfolios': () => Response.json([PORTFOLIO]),
      [`/api/portfolios/${ID}/daily-move`]: () => problem(500, 'Internal Server Error'),
      [`/api/portfolios/${ID}/news/relevant`]: () => Response.json([]),
      '/api/risk/alerts': () => Response.json({ asOf: null, alerts: [] }),
    });

    renderPage();

    const tile = await screen.findByRole('article', { name: 'Core Balanced' });
    expect(await within(tile).findByText('unavailable')).toBeInTheDocument();
    expect(await within(tile).findByRole('link', { name: '0' })).toBeInTheDocument();
    expect(await within(tile).findByText('no risk run')).toBeInTheDocument();
  });

  it('shows the empty state without portfolios', async () => {
    stubApi({
      '/api/portfolios': () => Response.json([]),
      '/api/risk/alerts': () => Response.json({ asOf: null, alerts: [] }),
    });

    renderPage();

    expect(await screen.findByText('No portfolios yet')).toBeInTheDocument();
  });
});
