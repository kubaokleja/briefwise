package com.briefwise.jobs.infrastructure.market;

import com.briefwise.jobs.domain.port.MarketPipeline;
import com.briefwise.market.MarketFacade;
import com.briefwise.market.MarketFacade.RefreshSummaryView;
import com.briefwise.shared.domain.model.Ticker;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class FacadeMarketPipeline implements MarketPipeline {

    private final MarketFacade market;

    FacadeMarketPipeline(MarketFacade market) {
        this.market = market;
    }

    @Override
    public Map<String, Object> importPrices() {
        RefreshSummaryView s = market.refreshPrices();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tickersRead", s.tickersRead());
        result.put("rowsRead", s.rowsRead());
        result.put("rowsInserted", s.rowsInserted());
        result.put("rowsUpdated", s.rowsUpdated());
        result.put("unknownTickers", s.unknownTickers().stream().map(Ticker::symbol).toList());
        result.put("rejected", s.rejected().stream().map(r -> r.ticker().symbol() + ": " + r.reason()).toList());
        result.put("rejectedCount", s.rejected().size());
        return result;
    }
}
