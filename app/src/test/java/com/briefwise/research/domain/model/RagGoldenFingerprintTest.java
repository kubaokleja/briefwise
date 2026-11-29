package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.research.domain.model.RagGoldenCase.Anchor;
import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.shared.domain.model.Ticker;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RagGoldenFingerprintTest {

    private static final Anchor ANCHOR = new Anchor(new AccessionNo("0000320193-26-000026"), "7", "a span of text");

    @Test
    void the_same_cases_give_the_same_fingerprint_whatever_the_ticker_order() {
        RagGoldenCase a = multi(Set.of(new Ticker("AAPL"), new Ticker("MSFT")));
        RagGoldenCase b = multi(Set.of(new Ticker("MSFT"), new Ticker("AAPL")));

        assertThat(RagGoldenFingerprint.of(List.of(a))).isEqualTo(RagGoldenFingerprint.of(List.of(b)));
        assertThat(RagGoldenFingerprint.of(List.of(a)).cases()).isEqualTo(1);
    }

    @Test
    void any_label_change_changes_the_hash() {
        RagGoldenCase base = single("q?", "a span of text");
        String hash = RagGoldenFingerprint.of(List.of(base)).sha256();

        assertThat(RagGoldenFingerprint.of(List.of(single("q2?", "a span of text"))).sha256()).isNotEqualTo(hash);
        assertThat(RagGoldenFingerprint.of(List.of(single("q?", "another span"))).sha256()).isNotEqualTo(hash);
        assertThat(RagGoldenFingerprint.of(List.of(base, base)).sha256()).isNotEqualTo(hash);
    }

    private static RagGoldenCase single(String question, String span) {
        return new RagGoldenCase("c", question, Kind.ANSWERABLE, Set.of(new Ticker("AAPL")),
                List.of(new Anchor(ANCHOR.accessionNo(), "7", span)));
    }

    private static RagGoldenCase multi(Set<Ticker> tickers) {
        return new RagGoldenCase("m", "q?", Kind.MULTI_TICKER, tickers, List.of(ANCHOR, ANCHOR));
    }
}
