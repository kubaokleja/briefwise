package com.briefwise.portfolio.domain.port;

import com.briefwise.portfolio.domain.model.PortfolioDailyMove;
import com.briefwise.portfolio.domain.model.ValuedPortfolio;
import com.briefwise.portfolio.domain.model.ValuedPortfolio.ValuedPosition;
import java.util.List;
import java.util.UUID;

/** Inbound port: the portfolio use cases. Implemented by a package-private application service. */
public interface PortfolioQueries {

    /** @throws com.briefwise.portfolio.domain.model.PortfolioNotFoundException if the portfolio does not exist */
    ValuedPortfolio getPortfolio(UUID portfolioId);

    List<ValuedPortfolio> listPortfolios();

    /** @throws com.briefwise.portfolio.domain.model.PortfolioNotFoundException if the portfolio does not exist */
    List<ValuedPosition> getHoldings(UUID portfolioId);

    /** @throws com.briefwise.portfolio.domain.model.PortfolioNotFoundException if the portfolio does not exist */
    PortfolioDailyMove getDailyMove(UUID portfolioId);
}
