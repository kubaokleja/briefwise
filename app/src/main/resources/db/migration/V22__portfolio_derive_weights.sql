-- Context: portfolio (M3 slice 1, ADR 0042). A weight is no longer stored: it is quantity x latest close divided by
-- the portfolio's total, computed on read, so it cannot go stale when prices move and the weights of the priced
-- positions sum to 1 by construction. quantity is the only fact a holding records.
ALTER TABLE positions DROP COLUMN weight;
