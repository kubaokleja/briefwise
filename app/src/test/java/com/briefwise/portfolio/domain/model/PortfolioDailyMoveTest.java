package com.briefwise.portfolio.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PortfolioDailyMoveTest {

    private static final Ticker AAPL = new Ticker("AAPL");
    private static final Ticker MSFT = new Ticker("MSFT");
    private static final Ticker AGG = new Ticker("AGG");
    private static final LocalDate MON = LocalDate.parse("2026-10-26");
    private static final LocalDate TUE = LocalDate.parse("2026-10-27");

    /** Quantities 5, 3, 2 at a previous close of 100: weights 0.5, 0.3, 0.2. */
    private final Portfolio portfolio = new Portfolio(UUID.randomUUID(), new ClientId(UUID.randomUUID()), "Test",
            RiskProfile.BALANCED, List.of(
                    new Position(AAPL, new BigDecimal("5")),
                    new Position(MSFT, new BigDecimal("3")),
                    new Position(AGG, new BigDecimal("2"))));

    private static InstrumentMove move(Ticker ticker, LocalDate date, String changePercent) {
        BigDecimal previous = new BigDecimal("100");
        BigDecimal close = previous.add(new BigDecimal(changePercent));
        return new InstrumentMove(ticker, date, close, previous, new BigDecimal(changePercent));
    }

    @Test
    void portfolio_change_is_the_weighted_sum_of_position_changes() {
        PortfolioDailyMove m = PortfolioDailyMove.of(portfolio, Map.of(
                AAPL, move(AAPL, TUE, "2.0000"), MSFT, move(MSFT, TUE, "-1.0000"), AGG, move(AGG, TUE, "0.1234")));

        // 0.5 x 2 + 0.3 x -1 + 0.2 x 0.1234 = 1 - 0.3 + 0.02468 -> 0.0247 rounded per position
        assertThat(m.positions()).extracting(PortfolioDailyMove.PositionMove::contribution)
                .containsExactly(new BigDecimal("1.0000"), new BigDecimal("-0.3000"), new BigDecimal("0.0247"));
        assertThat(m.changePercent()).contains(new BigDecimal("0.7247"));
        assertThat(m.unpriced()).isEmpty();
        assertThat(m.asOf()).contains(TUE);
    }

    @Test
    void weights_are_taken_at_the_previous_close_so_the_sum_is_the_actual_return() {
        // one unit each: 100 -> 150 and 300 -> 300, so the portfolio went from 400 to 450: +12.5%
        Portfolio two = new Portfolio(UUID.randomUUID(), new ClientId(UUID.randomUUID()), "Two", RiskProfile.BALANCED,
                List.of(new Position(AAPL, BigDecimal.ONE), new Position(MSFT, BigDecimal.ONE)));

        PortfolioDailyMove m = PortfolioDailyMove.of(two, Map.of(
                AAPL, new InstrumentMove(AAPL, TUE, new BigDecimal("150"), new BigDecimal("100"),
                        new BigDecimal("50.0000")),
                MSFT, new InstrumentMove(MSFT, TUE, new BigDecimal("300"), new BigDecimal("300"),
                        new BigDecimal("0.0000"))));

        assertThat(m.changePercent()).contains(new BigDecimal("12.5000"));
        assertThat(m.positions()).extracting(PortfolioDailyMove.PositionMove::ticker).containsExactly(MSFT, AAPL);
    }

    @Test
    void unpriced_positions_are_listed_and_add_nothing() {
        PortfolioDailyMove m = PortfolioDailyMove.of(portfolio, Map.of(
                AAPL, move(AAPL, TUE, "2.0000"), AGG, move(AGG, MON, "-0.5000")));

        assertThat(m.unpriced()).containsExactly(MSFT);
        // priced values 500 and 200: 5/7 x 2 + 2/7 x -0.5
        assertThat(m.changePercent()).contains(new BigDecimal("1.2857"));
        assertThat(m.asOf()).contains(TUE);
        assertThat(m.positions()).extracting(PortfolioDailyMove.PositionMove::date).containsExactly(TUE, MON);
    }

    @Test
    void no_prices_means_no_change_rather_than_zero() {
        PortfolioDailyMove m = PortfolioDailyMove.of(portfolio, Map.of());

        assertThat(m.changePercent()).isEmpty();
        assertThat(m.asOf()).isEmpty();
        assertThat(m.unpriced()).containsExactly(AAPL, MSFT, AGG);
    }
}
