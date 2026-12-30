package com.briefwise.risk.infrastructure.market;

import com.briefwise.market.MarketFacade;
import com.briefwise.risk.domain.port.PriceHistory;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

@Component
class FacadePriceHistory implements PriceHistory {

    private final MarketFacade market;

    FacadePriceHistory(MarketFacade market) {
        this.market = market;
    }

    @Override
    public NavigableMap<LocalDate, Double> closes(Ticker ticker, LocalDate from, LocalDate to) {
        NavigableMap<LocalDate, Double> closes = new TreeMap<>();
        market.getPriceHistory(ticker, from, to).forEach(p -> closes.put(p.date(), p.close().doubleValue()));
        return closes;
    }
}
