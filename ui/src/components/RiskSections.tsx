import { lazy, Suspense, useState } from 'react';
import type { Alerts, Forecasts, Portfolio, PortfolioRisk, VolatilityHistory } from '../api/types';
import { useApi } from '../api/useApi';
import { formatDate, formatPercent } from '../lib/format';
import { alertsFor, heatCells, toChartPoints } from '../lib/risk';
import { AlertList } from './Alerts';
import { Percent } from './Num';
import { Empty, ErrorPanel, Loading } from './States';

// The chart library is larger than the rest of the app together: load it only where a chart is shown.
const VolatilityChart = lazy(() => import('./VolatilityChart').then((m) => ({ default: m.VolatilityChart })));

function Section({ id, title, children }: { id: string; title: string; children: React.ReactNode }) {
  return (
    <section aria-labelledby={id} className="rounded border border-line bg-surface-1 p-4">
      <h2 id={id} className="mb-3 text-sm font-medium text-muted">
        {title}
      </h2>
      {children}
    </section>
  );
}

/** M3 risk on the Portfolio screen: VaR against its limit, open alerts, position heatmap, volatility chart. */
export function RiskSections({ portfolio }: { portfolio: Portfolio }) {
  return (
    <>
      <VarSection portfolioId={portfolio.id} />
      <AlertsSection portfolio={portfolio} />
      <HeatmapSection portfolio={portfolio} />
      <VolatilitySection tickers={portfolio.positions.map((p) => p.ticker)} />
    </>
  );
}

function VarSection({ portfolioId }: { portfolioId: string }) {
  const risk = useApi<PortfolioRisk>(`/api/risk/portfolios/${portfolioId}`);
  return (
    <Section id="var-heading" title="Portfolio Value at Risk">
      {risk.status === 'loading' && <Loading label="Loading risk" />}
      {risk.status === 'error' && <ErrorPanel error={risk.error} onRetry={risk.reload} />}
      {risk.status === 'success' && <VarFigure risk={risk.data} />}
    </Section>
  );
}

function VarFigure({ risk }: { risk: PortfolioRisk }) {
  if (risk.var95 === null || risk.dataThrough === null) {
    return <Empty title="Not enough price history" hint="The holdings need 60 shared trading days." />;
  }
  const above = risk.var95 > risk.var95Limit;
  return (
    <>
      <p className="flex flex-wrap items-baseline gap-x-3 text-sm">
        <span className="text-muted">1-day 95% VaR</span>
        <span className="text-lg">
          <Percent points={risk.var95 * 100} />
        </span>
        <span className={above ? 'text-warning' : 'text-muted'}>
          {above ? '▲ above' : 'within'} the {formatPercent(risk.var95Limit * 100)} limit
        </span>
      </p>
      <p className="mt-1 text-xs text-muted">
        On 19 of 20 days the model expects a loss smaller than this. {risk.modelName} {risk.modelVersion} · data
        through {formatDate(risk.dataThrough)}
      </p>
    </>
  );
}

function AlertsSection({ portfolio }: { portfolio: Portfolio }) {
  const alerts = useApi<Alerts>('/api/risk/alerts');
  return (
    <Section id="alerts-heading" title="Open risk alerts">
      {alerts.status === 'loading' && <Loading label="Loading alerts" />}
      {alerts.status === 'error' && <ErrorPanel error={alerts.error} onRetry={alerts.reload} />}
      {alerts.status === 'success' && <OpenAlerts portfolio={portfolio} alerts={alerts.data} />}
    </Section>
  );
}

function OpenAlerts({ portfolio, alerts }: { portfolio: Portfolio; alerts: Alerts }) {
  if (alerts.asOf === null) {
    return <Empty title="No risk run yet" hint="Alerts appear after the daily quant batch." />;
  }
  const mine = alertsFor(portfolio, alerts.alerts);
  return mine.length === 0 ? (
    <Empty title="No open alerts" hint={`Checked for ${formatDate(alerts.asOf)}.`} />
  ) : (
    <AlertList alerts={mine} />
  );
}

function HeatmapSection({ portfolio }: { portfolio: Portfolio }) {
  const forecasts = useApi<Forecasts>('/api/risk/forecasts');
  return (
    <Section id="heat-heading" title="Position risk: 1-day 95% VaR per instrument">
      {forecasts.status === 'loading' && <Loading label="Loading forecasts" />}
      {forecasts.status === 'error' && <ErrorPanel error={forecasts.error} onRetry={forecasts.reload} />}
      {forecasts.status === 'success' && <Heatmap portfolio={portfolio} forecasts={forecasts.data} />}
    </Section>
  );
}

function Heatmap({ portfolio, forecasts }: { portfolio: Portfolio; forecasts: Forecasts }) {
  if (forecasts.forecasts.length === 0) {
    return <Empty title="No forecasts yet" hint="The daily quant batch writes them." />;
  }
  const source = forecasts.forecasts[0];
  const cells = heatCells(portfolio, forecasts.forecasts);
  return (
    <>
      <ul className="grid grid-cols-2 gap-0.5 sm:grid-cols-4 lg:grid-cols-6">
        {cells.map((cell) => (
          <li
            key={cell.ticker}
            className="rounded px-2 py-2 text-xs"
            // one hue, stronger = riskier; the value is printed, so the shade is only a hint
            style={{
              background:
                cell.heat === null ? 'var(--color-surface-2)' : `rgb(57 135 229 / ${0.12 + 0.48 * cell.heat})`,
            }}
          >
            <p className="font-mono text-sm">{cell.ticker}</p>
            <p>{cell.var95 === null ? 'no forecast' : <Percent points={cell.var95 * 100} />}</p>
            <p className="text-muted">
              {cell.weight === null ? 'unpriced' : `weight ${formatPercent(cell.weight * 100, { fractionDigits: 0 })}`}
              {cell.stale && ' · old data'}
            </p>
          </li>
        ))}
      </ul>
      {source && (
        <p className="mt-2 text-xs text-muted">
          {source.modelName} {source.modelVersion} · forecast from {formatDate(source.asOf)}
        </p>
      )}
    </>
  );
}

function VolatilitySection({ tickers }: { tickers: string[] }) {
  const [ticker, setTicker] = useState(tickers[0] ?? '');
  if (!ticker) {
    return null;
  }
  return (
    <Section id="vol-heading" title="Volatility: forecast and realised">
      <label className="mb-3 flex items-center gap-2 text-sm">
        <span className="text-muted">Instrument</span>
        <select
          value={ticker}
          onChange={(e) => setTicker(e.target.value)}
          className="rounded border border-line bg-surface-2 px-2 py-1 font-mono"
        >
          {tickers.map((t) => (
            <option key={t}>{t}</option>
          ))}
        </select>
      </label>
      <VolatilityHistoryChart ticker={ticker} />
    </Section>
  );
}

function VolatilityHistoryChart({ ticker }: { ticker: string }) {
  const history = useApi<VolatilityHistory>(`/api/risk/instruments/${encodeURIComponent(ticker)}/volatility?days=120`);
  if (history.status === 'loading') {
    return <Loading label="Loading volatility" />;
  }
  if (history.status === 'error') {
    return <ErrorPanel error={history.error} onRetry={history.reload} />;
  }
  return history.data.points.length === 0 ? (
    <Empty title="No prices for this instrument" />
  ) : (
    <Suspense fallback={<Loading label="Loading chart" />}>
      <VolatilityChart ticker={ticker} data={toChartPoints(history.data.points)} />
    </Suspense>
  );
}
