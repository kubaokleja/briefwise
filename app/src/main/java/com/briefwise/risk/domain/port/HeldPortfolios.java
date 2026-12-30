package com.briefwise.risk.domain.port;

import com.briefwise.risk.domain.model.RiskBand;
import com.briefwise.shared.domain.model.Ticker;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface HeldPortfolios {

    List<HeldPortfolio> all();

    /** @throws com.briefwise.shared.domain.exception.ResourceNotFoundException if the portfolio does not exist */
    HeldPortfolio byId(UUID portfolioId);

    /** @param weights fraction of the portfolio per priced holding; holdings without a price are not in it */
    record HeldPortfolio(UUID id, String name, RiskBand band, Map<Ticker, Double> weights) {}
}
