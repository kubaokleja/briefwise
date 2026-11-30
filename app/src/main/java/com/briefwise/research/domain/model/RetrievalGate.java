package com.briefwise.research.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * The retrieval merge gate (ADR 0035): filtered recall@5 must not fall below the committed baseline. The run is
 * deterministic (snapshot vectors, replayed queries), so there is no allowance beyond float noise ({@value #EPSILON}).
 * <p>
 * Comparable only on the same golden set (ADR 0022 rule): otherwise {@code NOT_COMPARABLE}, which fails, unless
 * {@code acceptNewBaseline} makes it {@code BASELINE_ACCEPTED}. The flag applies only to a not-comparable run, so it
 * cannot hide a regression. Model, chunker version, query provider, search method and query rewriting are what a
 * change measures:
 * compared, and named in the message.
 */
public record RetrievalGate(boolean acceptNewBaseline) {

    static final double EPSILON = 1e-9;

    public enum Verdict {
        NO_BASELINE, PASSED, REGRESSED, NOT_COMPARABLE, BASELINE_ACCEPTED;

        public boolean passed() {
            return this == NO_BASELINE || this == PASSED || this == BASELINE_ACCEPTED;
        }
    }

    public record Result(Verdict verdict, double recallAt5, Optional<RetrievalBaseline> baseline, String message) {
    }

    public Result check(RetrievalBaseline run, Optional<RetrievalBaseline> baseline) {
        Objects.requireNonNull(run, "run");
        if (baseline.isEmpty()) {
            return new Result(Verdict.NO_BASELINE, run.filteredRecallAt5(), baseline,
                    "no baseline yet; commit latest.json as baseline.json to start gating");
        }
        RetrievalBaseline base = baseline.get();
        String scores = String.format(Locale.ROOT, "filtered recall@5 %.4f vs baseline %.4f (%+.4f)",
                run.filteredRecallAt5(), base.filteredRecallAt5(), run.filteredRecallAt5() - base.filteredRecallAt5());
        RagGoldenFingerprint golden = run.golden();
        if (!golden.equals(base.golden())) {
            String why = "golden set " + golden.cases() + " cases " + golden.sha256().substring(0, 12) + " vs baseline "
                    + base.golden().cases() + " cases " + base.golden().sha256().substring(0, 12);
            if (acceptNewBaseline) {
                return new Result(Verdict.BASELINE_ACCEPTED, run.filteredRecallAt5(), baseline,
                        "new baseline accepted (" + why + "); " + scores + ", not gated; commit latest.json as "
                                + "baseline.json");
            }
            return new Result(Verdict.NOT_COMPARABLE, run.filteredRecallAt5(), baseline,
                    "not comparable with the baseline (" + why + "); " + scores + ", not gated; if the golden set "
                            + "change is intended, rerun with accept-new-baseline and commit latest.json as baseline.json");
        }
        boolean passed = run.filteredRecallAt5() >= base.filteredRecallAt5() - EPSILON;
        return new Result(passed ? Verdict.PASSED : Verdict.REGRESSED, run.filteredRecallAt5(), baseline,
                scores + changes(run, base));
    }

    private static String changes(RetrievalBaseline run, RetrievalBaseline base) {
        List<String> changes = new ArrayList<>();
        if (!run.model().equals(base.model())) {
            changes.add("model " + run.model() + " vs baseline " + base.model());
        }
        if (!run.chunkerVersion().equals(base.chunkerVersion())) {
            changes.add("chunker " + run.chunkerVersion() + " vs baseline " + base.chunkerVersion());
        }
        if (run.method() != base.method()) {
            changes.add("method " + run.method() + " vs baseline " + base.method());
        }
        if (run.rewrite() != base.rewrite()) {
            changes.add("query rewriting " + onOff(run.rewrite()) + " vs baseline " + onOff(base.rewrite()));
        }
        if (!run.queryProvider().equals(base.queryProvider())) {
            changes.add("query vectors " + run.queryProvider() + " vs baseline " + base.queryProvider());
        }
        return changes.isEmpty() ? "" : "; measured change: " + String.join(", ", changes);
    }

    private static String onOff(boolean value) {
        return value ? "on" : "off";
    }
}
