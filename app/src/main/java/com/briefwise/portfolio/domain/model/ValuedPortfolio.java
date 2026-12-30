package com.briefwise.portfolio.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A portfolio at its latest closes (ADR 0042). Market value = quantity x latest close; weight = market value divided
 * by the total of the priced positions, so those weights sum to 1 (up to rounding in the sixth decimal). A position
 * without a price has neither, and the others' weights are then shares of what could be priced. Positions are ordered
 * by market value, largest first; unpriced ones last, by ticker.
 */
public record ValuedPortfolio(UUID id, ClientId clientId, String name, RiskProfile profile,
                              List<ValuedPosition> positions) {

    public record ValuedPosition(Ticker ticker, BigDecimal quantity, Optional<BigDecimal> marketValue,
                                 Optional<BigDecimal> weight, Optional<LocalDate> priceDate) {

        public ValuedPosition {
            Objects.requireNonNull(ticker, "ticker");
            Objects.requireNonNull(quantity, "quantity");
            Objects.requireNonNull(marketValue, "marketValue");
            Objects.requireNonNull(weight, "weight");
            Objects.requireNonNull(priceDate, "priceDate");
        }
    }

    public ValuedPortfolio {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(clientId, "clientId");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(profile, "profile");
        positions = List.copyOf(Objects.requireNonNull(positions, "positions"));
    }

    /** {@code moves} may lack tickers that have no price. */
    public static ValuedPortfolio of(Portfolio portfolio, Map<Ticker, InstrumentMove> moves) {
        BigDecimal total = portfolio.positions().stream()
                .flatMap(p -> value(p, moves).stream())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<ValuedPosition> valued = portfolio.positions().stream()
                .map(p -> {
                    Optional<BigDecimal> value = value(p, moves);
                    return new ValuedPosition(p.ticker(), p.quantity(), value,
                            value.map(v -> Weights.of(v, total)),
                            Optional.ofNullable(moves.get(p.ticker())).map(InstrumentMove::date));
                })
                .sorted(Comparator.<ValuedPosition, BigDecimal>comparing(p -> p.marketValue().orElse(BigDecimal.ZERO))
                        .reversed()
                        .thenComparing(p -> p.ticker().symbol()))
                .toList();
        return new ValuedPortfolio(portfolio.id(), portfolio.clientId(), portfolio.name(), portfolio.profile(), valued);
    }

    private static Optional<BigDecimal> value(Position position, Map<Ticker, InstrumentMove> moves) {
        return Optional.ofNullable(moves.get(position.ticker()))
                .map(m -> position.quantity().multiply(m.close()));
    }
}
