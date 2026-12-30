"""The batch's side of the Java-Python contract (ADR 0047).

Java owns the schema; this module only reads prices and writes ``risk_forecasts`` and ``quant_runs`` rows.
The SQL lives in ``sql/`` so that a Java test can run it too.
"""

from collections.abc import Mapping, Sequence
from dataclasses import asdict
from datetime import datetime
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

import pandas as pd

from briefwise_quant.forecasting import Forecast

SQL_DIR = Path(__file__).resolve().parent / "sql"


def sql(name: str) -> str:
    return (SQL_DIR / f"{name}.sql").read_text(encoding="utf-8")


def connection_arguments(environment: Mapping[str, str]) -> dict[str, str]:
    """psycopg arguments from the variables the Java app uses (``NEON_JDBC_URL``, user, password)."""
    missing = [n for n in ("NEON_JDBC_URL", "NEON_DB_USER", "NEON_DB_PASSWORD") if not environment.get(n)]
    if missing:
        raise RuntimeError(f"Missing environment variables: {', '.join(missing)}")
    url = urlsplit(environment["NEON_JDBC_URL"].removeprefix("jdbc:"))
    if url.scheme != "postgresql" or not url.hostname:
        raise RuntimeError("NEON_JDBC_URL must look like jdbc:postgresql://host/database")
    query = {key: values[-1] for key, values in parse_qs(url.query).items()}
    arguments = {
        "host": url.hostname,
        "port": str(url.port or 5432),
        "dbname": url.path.lstrip("/"),
        "user": environment["NEON_DB_USER"],
        "password": environment["NEON_DB_PASSWORD"],
    }
    # JDBC spells it channelBinding, libpq channel_binding; other JDBC-only parameters are dropped.
    for jdbc_name, libpq_name in (("sslmode", "sslmode"), ("channelBinding", "channel_binding")):
        if jdbc_name in query:
            arguments[libpq_name] = query[jdbc_name]
    return arguments


def price_frame(rows: Sequence[tuple]) -> pd.DataFrame:
    """``(ticker, date, close)`` rows to the wide frame the models read."""
    if not rows:
        raise RuntimeError("No prices in the database")
    long = pd.DataFrame(rows, columns=["ticker", "date", "close"])
    long["date"] = pd.to_datetime(long["date"])
    long["close"] = long["close"].astype(float)
    wide = long.pivot(index="date", columns="ticker", values="close").sort_index()
    wide.columns.name = None
    return wide


def load_prices(connection) -> pd.DataFrame:
    with connection.cursor() as cursor:
        cursor.execute(sql("select_prices"))
        return price_frame(cursor.fetchall())


def run_row(
    as_of, model_name: str, started_at: datetime, finished_at: datetime, rows: int, error: str | None
) -> dict:
    return {
        "as_of": as_of,
        "model_name": model_name,
        "status": "FAILED" if error else "SUCCEEDED",
        "rows_written": rows,
        "error": error,
        "started_at": started_at,
        "finished_at": finished_at,
    }


def save(connection, forecasts: Sequence[Forecast], run: dict) -> None:
    """Forecasts and their run row in one transaction: a reader never sees half a batch."""
    with connection.transaction(), connection.cursor() as cursor:
        if forecasts:
            cursor.executemany(sql("upsert_forecast"), [asdict(f) for f in forecasts])
        cursor.execute(sql("insert_run"), run)
