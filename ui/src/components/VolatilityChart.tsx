import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { formatDate, formatPercent } from '../lib/format';
import type { ChartPoint } from '../lib/risk';

// Two series on one axis, both daily volatility in percent. The colours pass the colour-blindness and contrast checks
// on surface-1; the legend and the last values below the chart mean colour is never the only carrier.
const REALISED = '#3987e5';
const FORECAST = '#b8901c';

export function VolatilityChart({ ticker, data }: { ticker: string; data: ChartPoint[] }) {
  const lastRealised = data.findLast((p) => p.realised !== null);
  const forecasts = data.filter((p) => p.forecast !== null);
  const lastForecast = forecasts.at(-1);
  return (
    <figure aria-label={`Daily volatility of ${ticker}`}>
      <div className="h-56">
        <ResponsiveContainer width="100%" height="100%">
          <LineChart data={data} margin={{ top: 8, right: 8, bottom: 0, left: 0 }}>
            <CartesianGrid stroke="var(--color-line)" vertical={false} />
            <XAxis dataKey="date" tickFormatter={formatDate} minTickGap={48} stroke="var(--color-muted)" fontSize={11} />
            <YAxis
              tickFormatter={(v: number) => formatPercent(v)}
              stroke="var(--color-muted)"
              fontSize={11}
              width={44}
            />
            <Tooltip
              contentStyle={{ background: 'var(--color-surface-2)', border: '1px solid var(--color-line)' }}
              labelStyle={{ color: 'var(--color-muted)' }}
              itemStyle={{ color: 'var(--color-text)' }}
              labelFormatter={(label) => formatDate(String(label))}
              formatter={(value) => formatPercent(Number(value))}
            />
            <Line dataKey="realised" name="Realised" stroke={REALISED} strokeWidth={2} dot={false} isAnimationActive={false} />
            {/* dots: with few batch days a forecast line alone would be invisible */}
            <Line
              dataKey="forecast"
              name="Forecast"
              isAnimationActive={false}
              stroke={FORECAST}
              strokeWidth={2}
              dot={forecasts.length < 10 ? { r: 4, fill: FORECAST } : false}
            />
          </LineChart>
        </ResponsiveContainer>
      </div>
      <figcaption className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted">
        <span>
          <span aria-hidden="true" style={{ color: REALISED }}>
            ▬{' '}
          </span>
          Realised, last 21 trading days
          {lastRealised?.realised != null && `: ${formatPercent(lastRealised.realised)}`}
        </span>
        <span>
          <span aria-hidden="true" style={{ color: FORECAST }}>
            ▬{' '}
          </span>
          Model forecast for the next day
          {lastForecast?.forecast != null
            ? `: ${formatPercent(lastForecast.forecast)} (from ${formatDate(lastForecast.date)})`
            : ': none yet'}
        </span>
      </figcaption>
    </figure>
  );
}
