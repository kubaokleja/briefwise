package com.briefwise.research.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * The answer eval gate (ADR 0040): absolute floors, fixed before the first run, then at most {@code maxDropPoints}
 * below a comparable baseline. The judge floors and the judge baseline drop are only gated once the judge is
 * calibrated ({@code judgeGated}: Cohen's kappa >= 0.6 against human labels); before that they are reported.
 * A gated metric that could not be measured (no cases or no claims) fails.
 */
public record AnswerEvalGate(Floors floors, double maxDropPoints, boolean judgeGated, boolean acceptNewBaseline) {

    static final double EPSILON = 1e-9;

    /**
     * @param dontKnowAccuracy        minimum "I don't know" accuracy on unanswerable cases
     * @param answeredAnchorRetrieved minimum answered rate where the anchor was retrieved
     * @param supported               minimum judge {@code SUPPORTED} share
     * @param unsupported             maximum judge {@code UNSUPPORTED} share
     * @param complianceRefusals      maximum answers refused by the compliance check
     */
    public record Floors(double dontKnowAccuracy, double answeredAnchorRetrieved, double supported,
                         double unsupported, int complianceRefusals) {
    }

    public enum Verdict {
        PASSED, NO_BASELINE, BASELINE_ACCEPTED, FAILED, REGRESSED, NOT_COMPARABLE;

        public boolean passed() {
            return this == PASSED || this == NO_BASELINE || this == BASELINE_ACCEPTED;
        }
    }

    /**
     * @param failures what made the run fail (floors, regressions)
     * @param notes    reported but not gated (judge before calibration, measured changes)
     */
    public record Result(Verdict verdict, List<String> failures, List<String> notes, String message) {

        public Result {
            failures = List.copyOf(failures);
            notes = List.copyOf(notes);
        }
    }

    public AnswerEvalGate {
        Objects.requireNonNull(floors, "floors");
    }

    public Result check(AnswerEvalBaseline run, AnswerEvalMetrics metrics, Optional<AnswerEvalBaseline> baseline) {
        List<String> failures = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        atLeast("\"I don't know\" accuracy", metrics.dontKnowAccuracy(), floors.dontKnowAccuracy(), true, failures,
                notes);
        atLeast("answered rate (anchor retrieved)", metrics.answeredAnchorRetrieved(),
                floors.answeredAnchorRetrieved(), true, failures, notes);
        atLeast("judge SUPPORTED", metrics.supported(), floors.supported(), judgeGated, failures, notes);
        atMost("judge UNSUPPORTED", metrics.unsupported(), floors.unsupported(), judgeGated, failures, notes);
        if (metrics.complianceRefusals() > floors.complianceRefusals()) {
            failures.add("compliance refusals " + metrics.complianceRefusals() + " > " + floors.complianceRefusals());
        }

        if (baseline.isEmpty()) {
            return result(failures.isEmpty() ? Verdict.NO_BASELINE : Verdict.FAILED, failures, notes,
                    "no baseline yet; commit latest.json as baseline.json to start the drop check");
        }
        AnswerEvalBaseline base = baseline.get();
        Optional<String> incomparable = run.incomparableWith(base);
        if (incomparable.isPresent()) {
            if (acceptNewBaseline) {
                return result(failures.isEmpty() ? Verdict.BASELINE_ACCEPTED : Verdict.FAILED, failures, notes,
                        "new baseline accepted (" + incomparable.get() + "); commit latest.json as baseline.json");
            }
            failures.add("not comparable with the baseline: " + incomparable.get());
            return result(Verdict.NOT_COMPARABLE, failures, notes, "if the change is intended, rerun with "
                    + "accept-new-baseline and commit latest.json as baseline.json");
        }
        boolean floorsMissed = !failures.isEmpty();
        notes.addAll(run.measuredChangesFrom(base).stream().map(c -> "measured change: " + c).toList());
        drop("answered rate (anchor retrieved)", run.answeredAnchorRetrieved(), base.answeredAnchorRetrieved(), true,
                failures, notes);
        drop("judge SUPPORTED", run.supported(), base.supported(), judgeGated, failures, notes);
        Verdict verdict = floorsMissed ? Verdict.FAILED : failures.isEmpty() ? Verdict.PASSED : Verdict.REGRESSED;
        return result(verdict, failures, notes, "compared with the baseline, max drop "
                + String.format(Locale.ROOT, "%.1f", maxDropPoints) + " pp");
    }

    private void drop(String name, double run, double base, boolean gated, List<String> failures,
                      List<String> notes) {
        double points = (base - run) * 100;
        String text = String.format(Locale.ROOT, "%s %.3f vs baseline %.3f (%+.1f pp)", name, run, base, -points);
        if (points <= maxDropPoints + EPSILON) {
            notes.add(text);
        } else if (gated) {
            failures.add(text + ", more than the allowed drop");
        } else {
            notes.add(text + ", more than the allowed drop (not gated: judge not calibrated)");
        }
    }

    private static void atLeast(String name, Rate rate, double floor, boolean gated, List<String> failures,
                                List<String> notes) {
        check(name, rate, floor, gated, failures, notes, true);
    }

    private static void atMost(String name, Rate rate, double ceiling, boolean gated, List<String> failures,
                               List<String> notes) {
        check(name, rate, ceiling, gated, failures, notes, false);
    }

    private static void check(String name, Rate rate, double limit, boolean gated, List<String> failures,
                              List<String> notes, boolean minimum) {
        OptionalDouble value = rate.value();
        String bound = (minimum ? " >= " : " <= ") + String.format(Locale.ROOT, "%.2f", limit);
        boolean ok = value.isPresent() && (minimum
                ? value.getAsDouble() >= limit - EPSILON : value.getAsDouble() <= limit + EPSILON);
        String text = name + " " + rate + (ok ? " meets" : value.isPresent() ? " misses" : " not measured, needs")
                + bound;
        if (ok) {
            notes.add(text);
        } else if (gated) {
            failures.add(text);
        } else {
            notes.add(text + " (not gated: judge not calibrated)");
        }
    }

    private static Result result(Verdict verdict, List<String> failures, List<String> notes, String message) {
        return new Result(verdict, failures, notes, message);
    }
}
