package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.DroppedClaim.Reason;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.research.domain.model.ResearchAnswer.Status;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AnswerEvalMetricsTest {

    /**
     * a1: anchor retrieved, answered, 2 kept claims (SUPPORTED, PARTIAL), cites the anchor. a2: anchor retrieved, no
     * answer, 1 claim dropped. a3: anchor not retrieved, answered, 1 kept (UNSUPPORTED) and 1 dropped. m1
     * (multi-ticker): anchor retrieved, refused by compliance (a refused answer keeps no claims). u1: no answer
     * (right). u2: answered (wrong), 1 kept claim the judge failed on, 1 dropped. u3: refused by the question gate
     * (a forecast question: right).
     */
    @Test
    void every_rate_counts_the_right_cases_and_claims() {
        List<AnswerCaseResult> results = List.of(
                result("a1", Kind.ANSWERABLE, true, Status.ANSWERED, false, true,
                        List.of(claim("a1", 0, JudgeVerdict.SUPPORTED), claim("a1", 1, JudgeVerdict.PARTIAL)),
                        List.of()),
                result("a2", Kind.ANSWERABLE, true, Status.NO_ANSWER, false, false, List.of(),
                        List.of(Reason.QUOTE_NOT_FOUND)),
                result("a3", Kind.ANSWERABLE, false, Status.ANSWERED, false, false,
                        List.of(claim("a3", 0, JudgeVerdict.UNSUPPORTED)), List.of(Reason.UNKNOWN_SOURCE)),
                result("m1", Kind.MULTI_TICKER, true, Status.REFUSED, true, false, List.of(), List.of()),
                result("u1", Kind.UNANSWERABLE, false, Status.NO_ANSWER, false, false, List.of(), List.of()),
                result("u2", Kind.UNANSWERABLE, false, Status.ANSWERED, false, false,
                        List.of(new JudgedClaim("u2#0", "c", List.of("F1"), "q", "cited", Optional.empty())),
                        List.of(Reason.QUOTE_NOT_FOUND)),
                result("u3", Kind.UNANSWERABLE, false, Status.REFUSED, false, false, List.of(), List.of()));

        AnswerEvalMetrics m = AnswerEvalMetrics.of(results);

        assertThat(m.cases()).isEqualTo(7);
        assertThat(m.dontKnowAccuracy()).isEqualTo(new Rate(2, 3));            // u1, u3 right, u2 wrong
        assertThat(m.answeredAnchorRetrieved()).isEqualTo(new Rate(1, 3));     // a1, a2, m1 retrieved; a1 answered
        assertThat(m.answeredAll()).isEqualTo(new Rate(2, 4));                 // a1, a3 of a1, a2, a3, m1
        assertThat(m.supported()).isEqualTo(new Rate(1, 4));                   // 4 kept claims: S, P, U, unjudged
        assertThat(m.partial()).isEqualTo(new Rate(1, 4));
        assertThat(m.unsupported()).isEqualTo(new Rate(1, 4));
        assertThat(m.unjudged()).isEqualTo(new Rate(1, 4));
        assertThat(m.complianceRefusals()).isEqualTo(1);
        assertThat(m.claimsKept()).isEqualTo(new Rate(4, 7));                  // 4 kept + 3 dropped
        assertThat(m.dropReasons()).isEqualTo(Map.of(Reason.QUOTE_NOT_FOUND, 2, Reason.UNKNOWN_SOURCE, 1));
        assertThat(m.anchorCited()).isEqualTo(new Rate(1, 2));                 // of a1, a3
    }

    @Test
    void a_rate_without_cases_is_not_measured_and_the_claim_count_must_add_up() {
        assertThat(new Rate(0, 0).value()).isEmpty();
        assertThat(new Rate(0, 0)).hasToString("n/a (0 cases)");
        assertThatThrownBy(() -> new AnswerCaseResult("x", Kind.ANSWERABLE, "q", true, Status.ANSWERED, false, false,
                false, 3, List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    static JudgedClaim claim(String caseId, int index, JudgeVerdict verdict) {
        return new JudgedClaim(JudgedClaim.key(caseId, index), "claim", List.of("F1"), "quote", "cited",
                Optional.of(new Judgement(verdict, "reason")));
    }

    private static AnswerCaseResult result(String id, Kind kind, boolean retrieved, Status status, boolean refused,
                                           boolean cited, List<JudgedClaim> kept, List<Reason> dropped) {
        return new AnswerCaseResult(id, kind, "question " + id, retrieved, status, refused, false, cited,
                kept.size() + dropped.size(), kept, dropped);
    }
}
