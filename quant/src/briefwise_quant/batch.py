"""The daily quant batch: read prices, forecast, write ``risk_forecasts`` (DESIGN 7.2, ADR 0047).

``--dry-run`` prints the forecasts and writes nothing.
"""

import argparse
import logging
import os
import sys
from datetime import UTC, datetime

from briefwise_quant import config, db
from briefwise_quant.forecasting import forecast

log = logging.getLogger(__name__)


def run(connection, dry_run: bool = False, now=lambda: datetime.now(UTC)) -> int:
    """Returns the number of forecasts. A failure is recorded in ``quant_runs`` and raised."""
    model_name = config.load()["selection"]["production"]
    started_at = now()
    as_of = None
    try:
        prices = db.load_prices(connection)
        as_of = prices.index[-1].date()
        forecasts = forecast(prices)
        if dry_run:
            for item in forecasts:
                print(item)
        else:
            row = db.run_row(as_of, model_name, started_at, now(), len(forecasts), None)
            db.save(connection, forecasts, row)
        return len(forecasts)
    except Exception as failure:
        if not dry_run:
            # Only the type and message: a connection error could carry more than belongs in a table.
            error = f"{type(failure).__name__}: {failure}"[:500]
            db.save(connection, [], db.run_row(as_of, model_name, started_at, now(), 0, error))
        raise


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--dry-run", action="store_true", help="print the forecasts, write nothing")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(name)s %(message)s")

    import psycopg

    with psycopg.connect(autocommit=True, **db.connection_arguments(os.environ)) as connection:
        count = run(connection, dry_run=args.dry_run)
    log.info("%s forecasts %s", count, "computed (dry run)" if args.dry_run else "written")
    return 0


if __name__ == "__main__":
    sys.exit(main())
