package com.briefwise.research.infrastructure.eval;

import com.briefwise.research.domain.model.RetrievalCaseResult;
import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import com.briefwise.research.domain.model.RetrievalCaseResult.Passage;
import com.briefwise.research.domain.model.RetrievalGate;
import com.briefwise.research.domain.model.RetrievalReport;
import com.briefwise.research.domain.model.RetrievalSummary;
import java.util.List;
import java.util.Locale;

/**
 * {@code latest.md} of the retrieval eval (ADR 0035, 0036, 0037): gate verdict, the metric table of the gated search
 * method and rewrite setting in both modes, the comparison of all methods with rewriting off and on, the top-1
 * similarity of answerable vs unanswerable cases, and the misses of the gated pair (filtered) with what the rewrite
 * added and their top passages.
 * Used as the PR comment and the workflow step summary. LF line endings on every OS.
 */
final class RetrievalMarkdown {

    private RetrievalMarkdown() {
    }

    static String render(RetrievalReport report, RetrievalGate.Result gate, int missPassages) {
        StringBuilder md = new StringBuilder("## RAG retrieval eval\n\n");
        md.append(String.format(Locale.ROOT, "**%s**: %s\n\n", gate.verdict(), gate.message()));
        md.append("Model `").append(report.model()).append("`, chunker `").append(report.chunkerVersion())
                .append("`, query vectors `").append(report.queryProvider()).append("`, golden set ")
                .append(report.golden().cases()).append(" cases (`")
                .append(report.golden().sha256(), 0, 12).append("`), ran ").append(report.ranAt()).append(".\n\n");
        md.append("Search method `").append(report.method()).append("`, query rewriting ")
                .append(report.rewrite() ? "on" : "off").append(" (gated).\n\n");
        md.append("| Mode | Cases | recall@5 | hit@5 | MRR@10 | nDCG@10 | ANN recall@5 |\n");
        md.append("|---|---|---|---|---|---|---|\n");
        for (RetrievalSummary s : report.gatedSummaries()) {
            md.append(String.format(Locale.ROOT, "| %s%s | %d | %.3f | %.3f | %.3f | %.3f | %.3f |\n",
                    s.mode(), s.mode() == Mode.FILTERED ? " (gated)" : "", s.answerableCases(), s.recallAt5(),
                    s.hitAt5(), s.mrrAt10(), s.ndcgAt10(), s.annRecallAt5()));
        }
        md.append("\nAll search methods, query rewriting off and on (ADR 0036, 0037):\n\n");
        md.append("| Method | Rewrite | Mode | recall@5 | hit@5 | MRR@10 | nDCG@10 | ANN recall@5 |\n");
        md.append("|---|---|---|---|---|---|---|---|\n");
        for (RetrievalSummary s : report.summaries()) {
            boolean gated = s.method() == report.method() && s.rewrite() == report.rewrite();
            md.append(String.format(Locale.ROOT, "| %s%s | %s | %s | %.3f | %.3f | %.3f | %.3f | %.3f |\n",
                    s.method(), gated ? " (gated)" : "", s.rewrite() ? "on" : "off", s.mode(), s.recallAt5(),
                    s.hitAt5(), s.mrrAt10(), s.ndcgAt10(), s.annRecallAt5()));
        }
        md.append("\nTop-1 similarity (input for the slice 7 \"I don't know\" decision):\n\n");
        md.append("| Mode | answerable mean | answerable min | unanswerable mean | unanswerable max |\n");
        md.append("|---|---|---|---|---|\n");
        for (RetrievalSummary s : report.gatedSummaries()) {
            md.append(String.format(Locale.ROOT, "| %s | %.3f | %.3f | %.3f | %.3f |\n", s.mode(),
                    s.meanTopSimilarityAnswerable(), s.minTopSimilarityAnswerable(),
                    s.meanTopSimilarityUnanswerable(), s.maxTopSimilarityUnanswerable()));
        }
        List<RetrievalCaseResult> misses = report.misses(Mode.FILTERED);
        md.append("\n### Misses (filtered): ").append(misses.size()).append("\n\n");
        for (RetrievalCaseResult r : misses) {
            md.append(String.format(Locale.ROOT, "- `%s` recall@5 %.2f: %s\n", r.caseId(),
                    r.scores().orElseThrow().recallAt5(), r.question()));
            r.applied().ifPresent(a -> md.append("  - rewritten: ").append(a).append('\n'));
            for (Passage p : r.top5().subList(0, Math.min(missPassages, r.top5().size()))) {
                md.append(String.format(Locale.ROOT, "  - %s %s #%d (%.3f)%s\n", p.accessionNo(), p.itemId(),
                        p.ordinal(), p.similarity(), p.relevant() ? " relevant" : ""));
            }
        }
        return md.toString();
    }
}
