import re
from contextlib import nullcontext
from dataclasses import fields
from datetime import date, datetime

import pytest

from briefwise_quant import batch, db
from briefwise_quant.forecasting import Forecast


def placeholders(name: str) -> set[str]:
    return set(re.findall(r"%\((\w+)\)s", db.sql(name)))


def test_the_upsert_takes_exactly_the_fields_of_a_forecast():
    assert placeholders("upsert_forecast") == {f.name for f in fields(Forecast)}


def test_the_run_insert_takes_exactly_the_run_row():
    moment = datetime(2026, 1, 2, 3, 4)

    assert placeholders("insert_run") == set(db.run_row(date(2026, 1, 2), "garch", moment, moment, 1, None))


def test_the_jdbc_url_of_the_app_becomes_psycopg_arguments():
    arguments = db.connection_arguments(
        {
            "NEON_JDBC_URL": "jdbc:postgresql://db.example.test/briefwise?sslmode=require&channelBinding=require&x=1",
            "NEON_DB_USER": "someone",
            "NEON_DB_PASSWORD": "secret",
        }
    )

    assert arguments == {
        "host": "db.example.test",
        "port": "5432",
        "dbname": "briefwise",
        "user": "someone",
        "password": "secret",
        "sslmode": "require",
        "channel_binding": "require",
    }


def test_missing_connection_variables_are_named():
    with pytest.raises(RuntimeError, match="NEON_DB_USER, NEON_DB_PASSWORD"):
        db.connection_arguments({"NEON_JDBC_URL": "jdbc:postgresql://h/d"})


def test_price_rows_become_one_column_per_ticker():
    frame = db.price_frame(
        [("B", date(2026, 1, 2), 2), ("A", date(2026, 1, 2), 1), ("A", date(2026, 1, 5), 3)]
    )

    assert list(frame.columns) == ["A", "B"]
    assert frame.loc["2026-01-05", "A"] == 3.0
    assert frame["B"].isna().iloc[-1]


def test_no_prices_is_an_error():
    with pytest.raises(RuntimeError, match="No prices"):
        db.price_frame([])


class FakeConnection:
    """Records what was executed; ``rows`` is what the price query returns."""

    def __init__(self, rows):
        self.rows = rows
        self.executed = []

    def cursor(self):
        connection = self

        class Cursor:
            def execute(self, statement, parameters=None):
                connection.executed.append((statement, parameters))

            def executemany(self, statement, parameters):
                connection.executed.append((statement, parameters))

            def fetchall(self):
                return connection.rows

        return nullcontext(Cursor())

    def transaction(self):
        return nullcontext()


def test_a_successful_run_writes_forecasts_and_a_succeeded_row(monkeypatch):
    item = Forecast("A", date(2026, 1, 5), 1, 0.01, 0.02, 0.03, "garch", "v", date(2026, 1, 5))
    monkeypatch.setattr(batch, "forecast", lambda prices: [item])
    connection = FakeConnection([("A", date(2026, 1, 5), 1)])

    assert batch.run(connection) == 1

    _, forecasts = connection.executed[1]
    _, run = connection.executed[2]
    assert forecasts[0]["ticker"] == "A"
    assert (run["status"], run["rows_written"], run["as_of"]) == ("SUCCEEDED", 1, date(2026, 1, 5))


def test_a_failed_run_is_recorded_and_raised(monkeypatch):
    def broken(prices):
        raise ValueError("boom")

    monkeypatch.setattr(batch, "forecast", broken)
    connection = FakeConnection([("A", date(2026, 1, 5), 1)])

    with pytest.raises(ValueError, match="boom"):
        batch.run(connection)

    _, run = connection.executed[-1]
    assert (run["status"], run["rows_written"], run["error"]) == ("FAILED", 0, "ValueError: boom")


def test_a_dry_run_writes_nothing(monkeypatch):
    monkeypatch.setattr(batch, "forecast", lambda prices: [])
    connection = FakeConnection([("A", date(2026, 1, 5), 1)])

    batch.run(connection, dry_run=True)

    assert len(connection.executed) == 1
