import { describe, expect, it } from 'vitest';
import type { Alert, Forecast, Portfolio, VolatilityPoint } from '../api/types';
import { alertsFor, heatCells, toChartPoints } from './risk';

const PORTFOLIO = {
  id: 'p1',
  positions: [
    { ticker: 'AGG', weight: 0.6 },
    { ticker: 'NVDA', weight: 0.4 },
    { ticker: 'NEW', weight: null },
  ],
} as Portfolio;

const forecast = (ticker: string, var95: number) => ({ ticker, var95, stale: false }) as Forecast;

describe('toChartPoints', () => {
  it('turns fractions into percent points and keeps gaps', () => {
    const points = [{ date: '2026-10-16', realisedVol: 0.012, predictedVol: null }] as VolatilityPoint[];

    expect(toChartPoints(points)).toEqual([{ date: '2026-10-16', realised: 1.2, forecast: null }]);
  });
});

describe('alertsFor', () => {
  it('takes the portfolio limit of this portfolio and alerts on held instruments', () => {
    const alerts = [
      { subjectType: 'PORTFOLIO', subject: 'p1' },
      { subjectType: 'PORTFOLIO', subject: 'p2' },
      { subjectType: 'INSTRUMENT', subject: 'NVDA' },
      { subjectType: 'INSTRUMENT', subject: 'TSLA' },
    ] as Alert[];

    expect(alertsFor(PORTFOLIO, alerts).map((a) => a.subject)).toEqual(['p1', 'NVDA']);
  });
});

describe('heatCells', () => {
  it('ranks by VaR, scales to the highest and keeps positions without a forecast', () => {
    const cells = heatCells(PORTFOLIO, [forecast('AGG', 0.0125), forecast('NVDA', 0.05)]);

    expect(cells.map((c) => [c.ticker, c.heat])).toEqual([
      ['NVDA', 1],
      ['AGG', 0.25],
      ['NEW', null],
    ]);
  });
});
