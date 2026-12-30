INSERT INTO risk_forecasts
    (ticker, as_of, horizon_days, predicted_vol, var_95, var_99, model_name, model_version, data_through)
VALUES
    (%(ticker)s, %(as_of)s, %(horizon_days)s, %(predicted_vol)s, %(var_95)s, %(var_99)s, %(model_name)s,
     %(model_version)s, %(data_through)s)
ON CONFLICT (ticker, as_of, horizon_days, model_name) DO UPDATE SET
    predicted_vol = EXCLUDED.predicted_vol,
    var_95 = EXCLUDED.var_95,
    var_99 = EXCLUDED.var_99,
    model_version = EXCLUDED.model_version,
    data_through = EXCLUDED.data_through,
    updated_at = now()
