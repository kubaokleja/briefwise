-- Context: risk. The contract with the Python quant batch (DESIGN 6.1, ADR 0047): quant/ writes rows, Java reads them.
-- The instrument is referenced by ticker, the natural key, with no foreign key into the market context.

CREATE TABLE risk_forecasts (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticker        VARCHAR(16) NOT NULL,
    as_of         DATE NOT NULL,                       -- the forecast is for the first trading day after this day
    horizon_days  SMALLINT NOT NULL CHECK (horizon_days > 0),
    predicted_vol DOUBLE PRECISION NOT NULL CHECK (predicted_vol > 0),   -- daily, not annualised
    var_95        DOUBLE PRECISION NOT NULL CHECK (var_95 > 0),          -- positive loss fraction (0.025 = 2.5%)
    var_99        DOUBLE PRECISION NOT NULL,
    model_name    VARCHAR(32) NOT NULL,
    model_version VARCHAR(80) NOT NULL,
    data_through  DATE NOT NULL,                       -- last close of this instrument that was used
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (var_99 >= var_95),
    CHECK (data_through <= as_of),
    UNIQUE (ticker, as_of, horizon_days, model_name)   -- re-runs update; serves "latest forecast for a ticker"
);

CREATE INDEX risk_forecasts_as_of ON risk_forecasts (as_of);   -- "all forecasts of one day"

-- One row per batch, so that Java can tell a stale or failed batch from a quiet one.
CREATE TABLE quant_runs (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    as_of         DATE,                                -- NULL when the run failed before prices were loaded
    model_name    VARCHAR(32) NOT NULL,
    status        VARCHAR(16) NOT NULL CHECK (status IN ('SUCCEEDED', 'FAILED')),
    rows_written  INTEGER NOT NULL CHECK (rows_written >= 0),
    error         TEXT,
    started_at    TIMESTAMPTZ NOT NULL,
    finished_at   TIMESTAMPTZ NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
