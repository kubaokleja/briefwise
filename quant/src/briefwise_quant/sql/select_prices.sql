SELECT i.ticker, p.trade_date, p.close
FROM daily_prices p
JOIN instruments i ON i.id = p.instrument_id
ORDER BY p.trade_date
