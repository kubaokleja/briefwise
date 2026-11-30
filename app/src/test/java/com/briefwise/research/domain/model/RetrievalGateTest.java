package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.research.domain.model.RetrievalGate.Result;
import com.briefwise.research.domain.model.RetrievalGate.Verdict;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RetrievalGateTest {

    private static final RagGoldenFingerprint GOLDEN = new RagGoldenFingerprint(45, "a".repeat(64));
    private static final RagGoldenFingerprint OTHER_GOLDEN = new RagGoldenFingerprint(46, "b".repeat(64));

    private final RetrievalGate gate = new RetrievalGate(false);

    @Test
    void no_baseline_passes_and_says_so() {
        Result r = gate.check(run(0.7, GOLDEN, "nomic"), Optional.empty());

        assertThat(r.verdict()).isEqualTo(Verdict.NO_BASELINE);
        assertThat(r.verdict().passed()).isTrue();
        assertThat(r.message()).contains("baseline.json");
    }

    @Test
    void equal_or_higher_recall_passes_and_any_drop_regresses() {
        assertThat(gate.check(run(0.7, GOLDEN, "nomic"), Optional.of(run(0.7, GOLDEN, "nomic"))).verdict())
                .isEqualTo(Verdict.PASSED);
        assertThat(gate.check(run(0.75, GOLDEN, "nomic"), Optional.of(run(0.7, GOLDEN, "nomic"))).verdict())
                .isEqualTo(Verdict.PASSED);
        Result dropped = gate.check(run(0.69, GOLDEN, "nomic"), Optional.of(run(0.7, GOLDEN, "nomic")));
        assertThat(dropped.verdict()).isEqualTo(Verdict.REGRESSED);
        assertThat(dropped.verdict().passed()).isFalse();
        assertThat(dropped.message()).contains("0.6900 vs baseline 0.7000");
    }

    @Test
    void float_noise_is_not_a_regression() {
        double sum = 0.1 + 0.2;   // 0.30000000000000004
        assertThat(gate.check(run(0.3, GOLDEN, "nomic"), Optional.of(run(sum, GOLDEN, "nomic"))).verdict())
                .isEqualTo(Verdict.PASSED);
    }

    @Test
    void a_model_change_is_gated_and_named() {
        Result r = gate.check(run(0.6, GOLDEN, "embeddinggemma-2"), Optional.of(run(0.7, GOLDEN, "nomic")));

        assertThat(r.verdict()).isEqualTo(Verdict.REGRESSED);
        assertThat(r.message()).contains("model embeddinggemma-2 vs baseline nomic");
    }

    @Test
    void a_search_method_change_is_gated_and_named() {
        RetrievalBaseline hybrid = new RetrievalBaseline("nomic", "chunks-1/512-64-100", "replay", SearchMode.HYBRID,
                false, GOLDEN, 0.65, 0.6, 0.5);

        Result r = gate.check(hybrid, Optional.of(run(0.6, GOLDEN, "nomic")));

        assertThat(r.verdict()).isEqualTo(Verdict.PASSED);
        assertThat(r.message()).contains("method HYBRID vs baseline VECTOR");
    }

    @Test
    void a_query_rewriting_change_is_gated_and_named() {
        RetrievalBaseline rewritten = new RetrievalBaseline("nomic", "chunks-1/512-64-100", "replay",
                SearchMode.VECTOR, true, GOLDEN, 0.55, 0.5, 0.5);

        Result r = gate.check(rewritten, Optional.of(run(0.6, GOLDEN, "nomic")));

        assertThat(r.verdict()).isEqualTo(Verdict.REGRESSED);
        assertThat(r.message()).contains("query rewriting on vs baseline off").doesNotContain("method");
    }

    @Test
    void another_golden_set_is_not_comparable_unless_accepted_and_the_flag_never_hides_a_regression() {
        Result refused = gate.check(run(0.9, OTHER_GOLDEN, "nomic"), Optional.of(run(0.7, GOLDEN, "nomic")));
        RetrievalGate accepting = new RetrievalGate(true);
        Result accepted = accepting.check(run(0.5, OTHER_GOLDEN, "nomic"), Optional.of(run(0.7, GOLDEN, "nomic")));
        Result stillRegressed = accepting.check(run(0.5, GOLDEN, "nomic"), Optional.of(run(0.7, GOLDEN, "nomic")));

        assertThat(refused.verdict()).isEqualTo(Verdict.NOT_COMPARABLE);
        assertThat(refused.verdict().passed()).isFalse();
        assertThat(refused.message()).contains("46 cases").contains("45 cases");
        assertThat(accepted.verdict()).isEqualTo(Verdict.BASELINE_ACCEPTED);
        assertThat(accepted.verdict().passed()).isTrue();
        assertThat(stillRegressed.verdict()).isEqualTo(Verdict.REGRESSED);
    }

    private static RetrievalBaseline run(double filteredRecall, RagGoldenFingerprint golden, String model) {
        return new RetrievalBaseline(model, "chunks-1/512-64-100", "replay", SearchMode.VECTOR, false, golden,
                filteredRecall, 0.5, 0.6);
    }
}
