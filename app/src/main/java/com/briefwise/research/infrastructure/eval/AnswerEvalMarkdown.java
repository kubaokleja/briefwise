package com.briefwise.research.infrastructure.eval;

import com.briefwise.research.domain.model.AnswerCaseResult;
import com.briefwise.research.domain.model.AnswerEvalBaseline;
import com.briefwise.research.domain.model.AnswerEvalGate;
import com.briefwise.research.domain.model.AnswerEvalMetrics;
import com.briefwise.research.domain.model.AnswerEvalReport;
import com.briefwise.research.domain.model.JudgeVerdict;
import com.briefwise.research.domain.model.JudgedClaim;
import com.briefwise.research.domain.model.ResearchAnswer.Status;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** {@code latest.md} of the answer eval (ADR 0040): the gate, the metrics and the cases that need a look. */
final class AnswerEvalMarkdown {

    private AnswerEvalMarkdown() {
    }

    static String render(AnswerEvalReport report, AnswerEvalGate.Result gate) {
        AnswerEvalBaseline run = report.run();
        AnswerEvalMetrics m = report.metrics();
        StringBuilder md = new StringBuilder();
        md.append("# Research answer eval\n\n");
        md.append("**").append(gate.verdict()).append("**: ").append(gate.message()).append("\n\n");
        gate.failures().forEach(f -> md.append("- FAIL ").append(f).append('\n'));
        gate.notes().forEach(n -> md.append("- ").append(n).append('\n'));
        md.append('\n');
        md.append("Answers: ").append(run.answerModel()).append(" prompt ").append(run.answerPromptVersion())
                .append(", search ").append(run.searchMode()).append(". Judge: ").append(run.judgeModel())
                .append(" prompt ").append(run.judgePromptVersion()).append(", ")
                .append(report.judgeGated() ? "calibrated, gated" : "not calibrated, reported only").append(". ");
        report.calibration().ifPresent(c -> md.append(String.format(Locale.ROOT,
                "Calibration (%s): %d claims, agreement %.2f, kappa %.2f. ", c.judgePromptVersion(),
                c.agreement().pairs(), c.agreement().percentAgreement(), c.agreement().kappa())));
        md.append("Corpus ").append(run.corpus()).append(", ").append(run.golden().cases()).append(" cases. ")
                .append(String.format(Locale.ROOT, "Cost %s USD (answers %s, judge %s).%n%n",
                        report.costUsd().stripTrailingZeros().toPlainString(),
                        report.answerCostUsd().stripTrailingZeros().toPlainString(),
                        report.judgeCostUsd().stripTrailingZeros().toPlainString()));

        md.append("| Metric | Value |\n|---|---|\n");
        row(md, "\"I don't know\" accuracy (unanswerable)", m.dontKnowAccuracy().toString());
        row(md, "Answered, anchor retrieved", m.answeredAnchorRetrieved().toString());
        row(md, "Answered, all answerable", m.answeredAll().toString());
        row(md, "Judge SUPPORTED", m.supported().toString());
        row(md, "Judge PARTIAL", m.partial().toString());
        row(md, "Judge UNSUPPORTED", m.unsupported().toString());
        row(md, "No judge verdict", m.unjudged().toString());
        row(md, "Compliance refusals", String.valueOf(m.complianceRefusals()));
        row(md, "Fallbacks (unusable answer)", String.valueOf(m.fallbacks()));
        row(md, "Claims kept by the validator", m.claimsKept().toString());
        row(md, "Drop reasons", m.dropReasons().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", ")));
        row(md, "Anchor cited (answered)", m.anchorCited().toString());

        md.append("\n## Cases to look at\n\n");
        md.append("Wrong status for the case kind, or a kept claim not judged SUPPORTED.\n\n");
        md.append("| Case | Kind | Status | Anchor retrieved | Verdicts |\n|---|---|---|---|---|\n");
        for (AnswerCaseResult c : report.cases()) {
            boolean wrongStatus = c.answerable() ? c.status() != Status.ANSWERED : !c.abstained();
            boolean doubtful = c.kept().stream().anyMatch(k -> !k.is(JudgeVerdict.SUPPORTED));
            if (wrongStatus || doubtful) {
                md.append("| ").append(c.caseId()).append(" | ").append(c.kind()).append(" | ").append(c.status())
                        .append(c.fallback() ? " (fallback)" : "").append(c.refusedByCompliance() ? " (compliance)" : "")
                        .append(" | ").append(c.answerable() ? (c.anchorRetrieved() ? "yes" : "no") : "-")
                        .append(" | ").append(c.kept().stream().map(AnswerEvalMarkdown::verdict)
                                .collect(Collectors.joining(", ")))
                        .append(" |\n");
            }
        }
        return md.toString();
    }

    private static String verdict(JudgedClaim claim) {
        return claim.judgement().map(j -> j.verdict().name()).orElse("none");
    }

    private static void row(StringBuilder md, String name, String value) {
        md.append("| ").append(name).append(" | ").append(value).append(" |\n");
    }
}
