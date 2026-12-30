package com.briefwise.market.domain.port;

import com.briefwise.market.domain.model.RefreshSummary;

/** Inbound port: replace stored history with a freshly downloaded one (ADR 0043). Idempotent. */
public interface PriceRefresh {

    /** @throws IllegalStateException if the snapshot is missing or malformed */
    RefreshSummary refresh();
}
