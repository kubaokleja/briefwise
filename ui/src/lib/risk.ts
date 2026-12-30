import type { Alert, Forecast, Portfolio, VolatilityPoint } from '../api/types';

// Pure mappers from the risk API to what the screens draw. The API sends fractions (0.015 = 1.5%); the screens show
// percent points.

export interface ChartPoint {
  date: string;
  realised: number | null;
  forecast: number | null;
}

export function toChartPoints(points: VolatilityPoint[]): ChartPoint[] {
  return points.map((p) => ({
    date: p.date,
    realised: p.realisedVol === null ? null : p.realisedVol * 100,
    forecast: p.predictedVol === null ? null : p.predictedVol * 100,
  }));
}

/** The alerts about this portfolio: its own limit, and the instruments it holds. */
export function alertsFor(portfolio: Portfolio, alerts: Alert[]): Alert[] {
  const held = new Set(portfolio.positions.map((p) => p.ticker));
  return alerts.filter((a) =>
    a.subjectType === 'PORTFOLIO' ? a.subject === portfolio.id : held.has(a.subject),
  );
}

export interface HeatCell {
  ticker: string;
  /** Fraction of the portfolio; null without a price. */
  weight: number | null;
  /** 1-day 95% VaR of the instrument; null without a forecast. */
  var95: number | null;
  stale: boolean;
  /** 0 (lowest in this portfolio) to 1 (highest); null without a forecast. */
  heat: number | null;
}

/** One cell per position, largest VaR first, positions without a forecast last. */
export function heatCells(portfolio: Portfolio, forecasts: Forecast[]): HeatCell[] {
  const byTicker = new Map(forecasts.map((f) => [f.ticker, f]));
  const max = Math.max(0, ...portfolio.positions.map((p) => byTicker.get(p.ticker)?.var95 ?? 0));
  return portfolio.positions
    .map((p) => {
      const forecast = byTicker.get(p.ticker);
      return {
        ticker: p.ticker,
        weight: p.weight,
        var95: forecast?.var95 ?? null,
        stale: forecast?.stale ?? false,
        heat: forecast && max > 0 ? forecast.var95 / max : null,
      };
    })
    .sort((a, b) => (b.var95 ?? -1) - (a.var95 ?? -1) || a.ticker.localeCompare(b.ticker));
}

export const ALERT_LABELS: Record<string, string> = {
  VOL_SPIKE: 'Volatility spike',
  VAR_BREACH: 'VaR breach',
  PORTFOLIO_VAR_LIMIT: 'Portfolio VaR above limit',
};
