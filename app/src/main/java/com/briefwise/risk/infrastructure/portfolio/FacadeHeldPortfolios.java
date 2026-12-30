package com.briefwise.risk.infrastructure.portfolio;

import com.briefwise.portfolio.PortfolioFacade;
import com.briefwise.portfolio.PortfolioFacade.PortfolioView;
import com.briefwise.risk.domain.model.RiskBand;
import com.briefwise.risk.domain.port.HeldPortfolios;
import com.briefwise.shared.domain.model.Ticker;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class FacadeHeldPortfolios implements HeldPortfolios {

    private final PortfolioFacade portfolios;

    FacadeHeldPortfolios(PortfolioFacade portfolios) {
        this.portfolios = portfolios;
    }

    @Override
    public List<HeldPortfolio> all() {
        return portfolios.listPortfolios().stream().map(FacadeHeldPortfolios::held).toList();
    }

    @Override
    public HeldPortfolio byId(UUID portfolioId) {
        return held(portfolios.getPortfolio(portfolioId));
    }

    private static HeldPortfolio held(PortfolioView view) {
        Map<Ticker, Double> weights = new LinkedHashMap<>();
        view.positions().forEach(p -> p.weight().ifPresent(w -> weights.put(p.ticker(), w.doubleValue())));
        return new HeldPortfolio(view.id(), view.name(), RiskBand.valueOf(view.riskProfile().name()), weights);
    }
}
