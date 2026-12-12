package com.briefwise.research.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What a later answer eval run is compared with (ADR 0040): the committed {@code baseline.json} or a run's own
 * summary. Comparable only on the same {@code golden} set, {@code corpus} and judge; the answer model, answer prompt
 * and search mode are what the gate measures.
 *
 * @param corpus                  filing {@code as-of}, chunker version and embedding model, e.g.
 *                                {@code 2026-11-15/chunker-v2/nomic-embed-text:v1.5}
 * @param answeredAnchorRetrieved the gated answered rate (cases with an anchor among the passages)
 * @param supported               the gated judge {@code SUPPORTED} share of kept claims
 */
public record AnswerEvalBaseline(RagGoldenFingerprint golden, String corpus, String judgeModel,
                                 String judgePromptVersion, String answerModel, String answerPromptVersion,
                                 String searchMode, double answeredAnchorRetrieved, double supported) {

    public AnswerEvalBaseline {
        Objects.requireNonNull(golden, "golden");
        Objects.requireNonNull(corpus, "corpus");
        Objects.requireNonNull(judgeModel, "judgeModel");
        Objects.requireNonNull(judgePromptVersion, "judgePromptVersion");
        Objects.requireNonNull(answerModel, "answerModel");
        Objects.requireNonNull(answerPromptVersion, "answerPromptVersion");
        Objects.requireNonNull(searchMode, "searchMode");
    }

    /** Why the two runs are not comparable, if they are not. */
    public Optional<String> incomparableWith(AnswerEvalBaseline base) {
        List<String> why = new ArrayList<>();
        if (!golden.equals(base.golden)) {
            why.add("golden set " + golden.cases() + " cases " + golden.sha256().substring(0, 12) + " vs "
                    + base.golden.cases() + " cases " + base.golden.sha256().substring(0, 12));
        }
        if (!corpus.equals(base.corpus)) {
            why.add("corpus " + corpus + " vs " + base.corpus);
        }
        if (!judgeModel.equals(base.judgeModel) || !judgePromptVersion.equals(base.judgePromptVersion)) {
            why.add("judge " + judgeModel + " " + judgePromptVersion + " vs " + base.judgeModel + " "
                    + base.judgePromptVersion);
        }
        return why.isEmpty() ? Optional.empty() : Optional.of(String.join(", ", why));
    }

    /** What changed on purpose between the runs: the things the gate measures. */
    public List<String> measuredChangesFrom(AnswerEvalBaseline base) {
        List<String> changes = new ArrayList<>();
        if (!answerModel.equals(base.answerModel)) {
            changes.add("answer model " + answerModel + " vs " + base.answerModel);
        }
        if (!answerPromptVersion.equals(base.answerPromptVersion)) {
            changes.add("answer prompt " + answerPromptVersion + " vs " + base.answerPromptVersion);
        }
        if (!searchMode.equals(base.searchMode)) {
            changes.add("search mode " + searchMode + " vs " + base.searchMode);
        }
        return changes;
    }
}
