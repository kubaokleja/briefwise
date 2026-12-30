-- Context: risk. Every number has a source: which model and which data an alert came from (ADR 0048).
ALTER TABLE risk_alerts
    ADD COLUMN model_name    VARCHAR(64),
    ADD COLUMN model_version VARCHAR(64),
    ADD COLUMN data_through  DATE;

UPDATE risk_alerts SET model_name = 'unrecorded', model_version = 'unrecorded', data_through = as_of;

ALTER TABLE risk_alerts
    ALTER COLUMN model_name SET NOT NULL,
    ALTER COLUMN model_version SET NOT NULL,
    ALTER COLUMN data_through SET NOT NULL;
