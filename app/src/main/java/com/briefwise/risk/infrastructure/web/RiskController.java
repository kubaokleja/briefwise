package com.briefwise.risk.infrastructure.web;

import com.briefwise.risk.RiskFacade;
import com.briefwise.risk.RiskFacade.AlertView;
import com.briefwise.risk.RiskFacade.ForecastView;
import com.briefwise.risk.RiskFacade.PortfolioRiskView;
import com.briefwise.risk.RiskFacade.PortfolioVarView;
import com.briefwise.risk.RiskFacade.VolatilityPointView;
import com.briefwise.shared.domain.model.Ticker;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inbound adapter: calls the facade only, no business logic. Volatility and VaR are fractions of value
 * (0.015 = 1.5%); every figure comes with its model and the newest price it used.
 */
@RestController
@RequestMapping("/api/risk")
class RiskController {

    private final RiskFacade facade;

    RiskController(RiskFacade facade) {
        this.facade = facade;
    }

    @GetMapping("/forecasts")
    ForecastsResponse forecasts() {
        RiskFacade.LatestForecastsView latest = facade.getLatestForecasts();
        return new ForecastsResponse(latest.asOf().orElse(null),
                latest.forecasts().stream().map(ForecastResponse::from).toList());
    }

    @GetMapping("/instruments/{ticker}/volatility")
    VolatilityHistoryResponse volatility(@PathVariable String ticker, @RequestParam(defaultValue = "90") int days) {
        Ticker symbol = new Ticker(ticker);
        return new VolatilityHistoryResponse(symbol.symbol(),
                facade.getVolatilityHistory(symbol, days).stream().map(VolatilityPointResponse::from).toList());
    }

    @GetMapping("/portfolios/{portfolioId}")
    PortfolioRiskResponse portfolio(@PathVariable UUID portfolioId) {
        return PortfolioRiskResponse.from(facade.getPortfolioRisk(portfolioId));
    }

    /** Without {@code date}: the alerts of the newest batch, which are the open ones. */
    @GetMapping("/alerts")
    AlertsResponse alerts(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                          LocalDate date) {
        RiskFacade.AlertsView view = date == null ? facade.getOpenAlerts()
                : new RiskFacade.AlertsView(Optional.of(date), facade.getAlerts(date));
        return new AlertsResponse(view.asOf().orElse(null),
                view.alerts().stream().map(AlertResponse::from).toList());
    }

    record ForecastResponse(String ticker, LocalDate asOf, int horizonDays, double predictedVol, double var95,
                            double var99, String modelName, String modelVersion, LocalDate dataThrough,
                            boolean stale) {
        static ForecastResponse from(ForecastView v) {
            return new ForecastResponse(v.ticker().symbol(), v.asOf(), v.horizonDays(), v.predictedVol(), v.var95(),
                    v.var99(), v.modelName(), v.modelVersion(), v.dataThrough(), v.stale());
        }
    }

    /** {@code asOf} is null before the first batch. */
    record ForecastsResponse(@Schema(types = {"string", "null"}, format = "date") LocalDate asOf,
                             List<ForecastResponse> forecasts) {
    }

    /**
     * {@code realisedVol}: over the 21 trading days up to {@code date}. The other figures are the forecast made from
     * {@code date}; all null when no batch ran that day.
     */
    record VolatilityPointResponse(
            LocalDate date,
            @Schema(types = {"number", "null"}) Double realisedVol,
            @Schema(types = {"number", "null"}) Double predictedVol,
            @Schema(types = {"number", "null"}) Double var95,
            @Schema(types = {"string", "null"}) String modelName,
            @Schema(types = {"string", "null"}) String modelVersion,
            @Schema(types = {"string", "null"}, format = "date") LocalDate dataThrough) {

        static VolatilityPointResponse from(VolatilityPointView v) {
            Optional<ForecastView> f = v.forecast();
            return new VolatilityPointResponse(v.date(), v.realisedVol().orElse(null),
                    f.map(ForecastView::predictedVol).orElse(null), f.map(ForecastView::var95).orElse(null),
                    f.map(ForecastView::modelName).orElse(null), f.map(ForecastView::modelVersion).orElse(null),
                    f.map(ForecastView::dataThrough).orElse(null));
        }
    }

    record VolatilityHistoryResponse(String ticker, List<VolatilityPointResponse> points) {
    }

    /** The VaR figures and their source are null when the holdings share too little price history. */
    record PortfolioRiskResponse(
            UUID portfolioId, String riskProfile, double var95Limit,
            @Schema(types = {"number", "null"}) Double var95,
            @Schema(types = {"number", "null"}) Double predictedVol,
            @Schema(types = {"integer", "null"}) Integer observations,
            @Schema(types = {"string", "null"}) String modelName,
            @Schema(types = {"string", "null"}) String modelVersion,
            @Schema(types = {"string", "null"}, format = "date") LocalDate dataThrough) {

        static PortfolioRiskResponse from(PortfolioRiskView v) {
            Optional<PortfolioVarView> r = v.var();
            return new PortfolioRiskResponse(v.portfolioId(), v.riskProfile(), v.limit(),
                    r.map(PortfolioVarView::var95).orElse(null), r.map(PortfolioVarView::predictedVol).orElse(null),
                    r.map(PortfolioVarView::observations).orElse(null),
                    r.map(PortfolioVarView::modelName).orElse(null),
                    r.map(PortfolioVarView::modelVersion).orElse(null), r.map(PortfolioVarView::asOf).orElse(null));
        }
    }

    record AlertResponse(String type, String subjectType, String subject, LocalDate asOf, double observed,
                         double threshold, String explanation, String modelName, String modelVersion,
                         LocalDate dataThrough) {
        static AlertResponse from(AlertView v) {
            return new AlertResponse(v.type(), v.subjectType(), v.subject(), v.asOf(), v.observed(), v.threshold(),
                    v.explanation(), v.modelName(), v.modelVersion(), v.dataThrough());
        }
    }

    record AlertsResponse(@Schema(types = {"string", "null"}, format = "date") LocalDate asOf,
                          List<AlertResponse> alerts) {
    }
}
