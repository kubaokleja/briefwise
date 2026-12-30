-- Context: risk. Alerts the daily job raised (ADR 0048). One per rule, subject and day, so a re-run adds nothing.
CREATE TABLE risk_alerts (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    alert_type   VARCHAR(32) NOT NULL CHECK (alert_type IN ('VOL_SPIKE', 'VAR_BREACH', 'PORTFOLIO_VAR_LIMIT')),
    subject_type VARCHAR(16) NOT NULL CHECK (subject_type IN ('INSTRUMENT', 'PORTFOLIO')),
    subject      VARCHAR(64) NOT NULL,                -- ticker, or portfolio id
    as_of        DATE NOT NULL,
    observed     DOUBLE PRECISION NOT NULL,           -- the number that fired the rule
    threshold    DOUBLE PRECISION NOT NULL,           -- and what it was compared with
    explanation  TEXT NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (alert_type, subject, as_of)
);

CREATE INDEX risk_alerts_as_of ON risk_alerts (as_of);   -- "alerts of one day"
