import type { Alert } from '../api/types';
import { formatDate } from '../lib/format';
import { ALERT_LABELS } from '../lib/risk';

/** Alert texts are fixed templates from the backend (ADR 0048), shown as text with their source. */
export function AlertList({ alerts }: { alerts: Alert[] }) {
  return (
    <ul className="space-y-2">
      {alerts.map((a) => (
        <li key={`${a.type}-${a.subject}`} className="rounded border border-warning/40 bg-warning/10 px-3 py-2 text-sm">
          <p className="font-medium text-warning">
            <span aria-hidden="true">▲ </span>
            {ALERT_LABELS[a.type] ?? a.type}
          </p>
          <p>{a.explanation}</p>
          <p className="mt-1 text-xs text-muted">
            {a.modelName} {a.modelVersion} · data through {formatDate(a.dataThrough)}
          </p>
        </li>
      ))}
    </ul>
  );
}
