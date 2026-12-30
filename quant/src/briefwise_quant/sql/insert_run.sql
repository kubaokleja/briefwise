INSERT INTO quant_runs (as_of, model_name, status, rows_written, error, started_at, finished_at)
VALUES (%(as_of)s, %(model_name)s, %(status)s, %(rows_written)s, %(error)s, %(started_at)s, %(finished_at)s)
