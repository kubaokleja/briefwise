package com.briefwise.portfolio.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ValuedPortfolioTest {

    private static final Ticker AAPL = new Ticker("AAPL");
    private static final Ticker MSFT = new Ticker("MSFT");
    private static final Ticker AGG = new Ticker("AGG");
    private static final LocalDate TUE = LocalDate.parse("2026-10-27");

    private final Portfolio portfolio = new Portfolio(UUID.randomUUID(), new ClientId(UUID.randomUUID()), "Test",
            RiskProfile.BALANCED, List.of(new Position(AAPL, new BigDecimal("1")),
                    new Position(MSFT, new BigDecimal("2")), new Position(AGG, new BigDecimal("3"))));

    private static InstrumentMove close(Ticker ticker, String close) {
        return new InstrumentMove(ticker, TUE, new BigDecimal(close), new BigDecimal(close), BigDecimal.ZERO);
    }

    @Test
    void weight_is_quantity_times_close_over_the_total_and_positions_are_ordered_by_value() {
        ValuedPortfolio valued = ValuedPortfolio.of(portfolio,
                Map.of(AAPL, close(AAPL, "100"), MSFT, close(MSFT, "200"), AGG, close(AGG, "100")));

        // values 100, 400, 300 of 800
        assertThat(valued.positions()).extracting(ValuedPortfolio.ValuedPosition::ticker)
                .containsExactly(MSFT, AGG, AAPL);
        assertThat(valued.positions()).extracting(p -> p.weight().orElseThrow().stripTrailingZeros().toPlainString())
                .containsExactly("0.5", "0.375", "0.125");
        assertThat(valued.positions().getFirst().marketValue()).contains(new BigDecimal("400"));
        assertThat(valued.positions().getFirst().priceDate()).contains(TUE);
    }

    @Test
    void an_unpriced_position_has_no_weight_and_the_rest_share_the_priced_total() {
        ValuedPortfolio valued = ValuedPortfolio.of(portfolio,
                Map.of(AAPL, close(AAPL, "100"), AGG, close(AGG, "100")));

        assertThat(valued.positions()).extracting(ValuedPortfolio.ValuedPosition::ticker)
                .containsExactly(AGG, AAPL, MSFT);
        assertThat(valued.positions().getLast().weight()).isEmpty();
        assertThat(valued.positions().getLast().marketValue()).isEmpty();
        assertThat(valued.positions().getFirst().weight().orElseThrow()).isEqualByComparingTo("0.75");
    }

    @Test
    void without_any_price_there_are_no_weights() {
        assertThat(ValuedPortfolio.of(portfolio, Map.of()).positions())
                .hasSize(3).allSatisfy(p -> assertThat(p.weight()).isEmpty());
    }
}
