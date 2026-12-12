package com.briefwise.research.infrastructure.ai;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.ClaimDraft;
import com.briefwise.research.domain.model.ClaimJudgeRequest;
import com.briefwise.research.domain.model.EvalBatch;
import com.briefwise.research.domain.model.JudgeVerdict;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The answer eval's two Message Batches (ADR 0040) against WireMock standing in for the Anthropic API (never a live
 * call): the request shape (production prompt and settings for the answers; judge model, prompt and schema for the
 * judge), valid / malformed / errored results, logging and usage at the batch price under the eval feature, the
 * budget refusal and the cancelled batch.
 */
class AnswerEvalBatchIT extends AbstractIntegrationTest {

    private static final String BATCHES = "/v1/messages/batches";
    private static final String BATCH_ID = "msgbatch_eval";
    private static final String FEATURE = "research-answer-eval";

    @Autowired
    AnthropicBatchAnswerer answerer;

    @Autowired
    AnthropicClaimJudge judge;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        WIREMOCK.resetAll();
        jdbc.update("DELETE FROM ai_generation_log");
        jdbc.update("DELETE FROM ai_daily_usage");
    }

    @Test
    void answers_use_the_production_request_and_a_usable_answer_carries_its_generation_id() {
        AnswerRequest request = ResearchAnswerPromptTest.request("Why is Apple down today?");
        stubBatch(succeeded(request.answerId().toString(), "claude-haiku-5-5", "{\"claims\": [{\"text\": "
                + "\"Apple fell after missing revenue estimates.\", \"sourceIds\": [\"N1\"], \"quote\": "
                + "\"Apple misses quarterly revenue estimates\"}]}", 90, 60, 1000));

        EvalBatch<AnswererResult> outcome = answerer.answerAll(List.of(request));

        EvalBatch.Completed<AnswererResult> completed = (EvalBatch.Completed<AnswererResult>) outcome;
        assertThat(completed.model()).isEqualTo("claude-haiku-5-5");
        assertThat(completed.results().get(request.answerId().toString()))
                .isInstanceOfSatisfying(AnswererResult.Drafted.class, d -> {
                    assertThat(d.claims()).containsExactly(new ClaimDraft(
                            "Apple fell after missing revenue estimates.", List.of("N1"),
                            "Apple misses quarterly revenue estimates"));
                    assertThat(d.generationId()).isPresent();
                });
        // 90 x 0.10 + 60 x 0.50 + 1,000 x 0.01 = 49 per 1M, half price in a batch
        assertThat(completed.costUsd()).isEqualByComparingTo("0.0000245");
        assertThat(jdbc.queryForList("SELECT feature, subject_id FROM ai_generation_log")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("feature", FEATURE)
                        .containsEntry("subject_id", request.answerId()));

        WIREMOCK.verify(postRequestedFor(urlPathEqualTo(BATCHES))
                .withRequestBody(matchingJsonPath("$.requests[0].custom_id", equalTo(request.answerId().toString())))
                .withRequestBody(matchingJsonPath("$.requests[0].params.model", equalTo("claude-haiku-5-5")))
                .withRequestBody(matchingJsonPath("$.requests[0].params.max_tokens", equalTo("2048")))
                .withRequestBody(matchingJsonPath("$.requests[0].params.output_config.effort", equalTo("low")))
                .withRequestBody(matchingJsonPath("$.requests[0].params.system[0].cache_control.type",
                        equalTo("ephemeral")))
                .withRequestBody(matchingJsonPath("$.requests[0].params.messages[0].content",
                        containing("<question>Why is Apple down today?</question>"))));
    }

    @Test
    void verdicts_come_back_under_the_claim_keys_and_an_unusable_or_failed_request_is_no_verdict() {
        ClaimJudgeRequest valid = claim("aapl-01#0");
        ClaimJudgeRequest malformed = claim("aapl-01#1");
        ClaimJudgeRequest errored = claim("aapl-02#0");
        stubBatch(String.join("\n",
                succeeded(id(valid), "test-judge", "{\"verdict\": \"PARTIAL\", \"reason\": \"Adds a cause.\"}",
                        100, 50, 0),
                succeeded(id(malformed), "test-judge", "Looks supported to me.", 100, 50, 0),
                "{\"custom_id\": \"" + id(errored) + "\", \"result\": {\"type\": \"errored\", \"error\": "
                        + "{\"type\": \"error\", \"error\": {\"type\": \"overloaded_error\", \"message\": \"busy\"}}}}"));

        EvalBatch<Optional<Judgement>> outcome = judge.judgeAll(List.of(valid, malformed, errored));

        EvalBatch.Completed<Optional<Judgement>> completed = (EvalBatch.Completed<Optional<Judgement>>) outcome;
        assertThat(completed.model()).isEqualTo("test-judge");
        assertThat(completed.results()).isEqualTo(Map.of(
                "aapl-01#0", Optional.of(new Judgement(JudgeVerdict.PARTIAL, "Adds a cause.")),
                "aapl-01#1", Optional.empty(),
                "aapl-02#0", Optional.empty()));
        // two billed results of 100 x 2.00 + 50 x 4.00 = 400 per 1M, half price; the errored one is free
        assertThat(completed.costUsd()).isEqualByComparingTo("0.0004");
        assertThat(jdbc.queryForObject("SELECT call_count FROM ai_daily_usage WHERE feature = ? AND usage_date = ?",
                Integer.class, FEATURE, LocalDate.now(ZoneOffset.UTC))).isEqualTo(3);

        WIREMOCK.verify(postRequestedFor(urlPathEqualTo(BATCHES))
                .withRequestBody(matchingJsonPath("$.requests.length()", equalTo("3")))
                .withRequestBody(matchingJsonPath("$.requests[0].custom_id", equalTo(id(valid))))
                .withRequestBody(matchingJsonPath("$.requests[0].params.model", equalTo("test-judge")))
                .withRequestBody(matchingJsonPath("$.requests[0].params.max_tokens", equalTo("512")))
                .withRequestBody(matchingJsonPath("$.requests[0].params.output_config.effort", equalTo("low")))
                .withRequestBody(matchingJsonPath(
                        "$.requests[0].params.output_config.format.schema.properties.verdict"))
                .withRequestBody(matchingJsonPath("$.requests[0].params.messages[0].content",
                        containing("<claim>Claim aapl-01#0.</claim>"))));
    }

    @Test
    void a_worst_case_estimate_above_the_remaining_budget_is_refused_before_anything_is_sent() {
        jdbc.update("INSERT INTO ai_daily_usage (usage_date, feature, call_count, cost_usd) VALUES (?, ?, 1, ?)",
                LocalDate.now(ZoneOffset.UTC), FEATURE, new BigDecimal("0.99999"));

        EvalBatch<Optional<Judgement>> outcome = judge.judgeAll(List.of(claim("aapl-01#0")));

        assertThat(outcome).isInstanceOfSatisfying(EvalBatch.Refused.class,
                r -> assertThat(r.reason()).contains("exceeds the remaining"));
        assertThat(WIREMOCK.getAllServeEvents()).isEmpty();
    }

    @Test
    void a_batch_that_outlives_max_wait_is_cancelled_and_its_billed_results_are_recorded_not_scored() {
        ClaimJudgeRequest done = claim("aapl-01#0");
        WIREMOCK.stubFor(post(urlPathEqualTo(BATCHES)).willReturn(okJson(batch("in_progress"))));
        WIREMOCK.stubFor(get(urlPathEqualTo(BATCHES + "/" + BATCH_ID)).inScenario("cancel")
                .whenScenarioStateIs(STARTED).willReturn(okJson(batch("in_progress"))));
        WIREMOCK.stubFor(post(urlPathEqualTo(BATCHES + "/" + BATCH_ID + "/cancel")).inScenario("cancel")
                .whenScenarioStateIs(STARTED).willReturn(okJson(batch("canceling"))).willSetStateTo("cancelled"));
        WIREMOCK.stubFor(get(urlPathEqualTo(BATCHES + "/" + BATCH_ID)).inScenario("cancel")
                .whenScenarioStateIs("cancelled").willReturn(okJson(batch("ended"))));
        WIREMOCK.stubFor(get(urlPathMatching(BATCHES + "/" + BATCH_ID + "/results")).willReturn(results(
                succeeded(id(done), "test-judge", "{\"verdict\": \"SUPPORTED\", \"reason\": \"Stated.\"}",
                        100, 50, 0))));

        EvalBatch<Optional<Judgement>> outcome = judge.judgeAll(List.of(done));

        assertThat(outcome).isEqualTo(new EvalBatch.Incomplete<Optional<Judgement>>(BATCH_ID,
                "judge batch cancelled after PT2S; the finished requests are recorded (0.0002 USD), not scored"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_generation_log", Integer.class)).isEqualTo(1);
    }

    @Test
    void no_requests_is_an_empty_run_without_a_batch() {
        assertThat(judge.judgeAll(List.of())).isInstanceOfSatisfying(EvalBatch.Completed.class,
                c -> assertThat(c.results()).isEmpty());
        assertThat(WIREMOCK.getAllServeEvents()).isEmpty();
    }

    private static ClaimJudgeRequest claim(String key) {
        return new ClaimJudgeRequest(key, UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)),
                "Claim " + key + ".", "the quoted words", JudgePromptTest.request().cited());
    }

    private static String id(ClaimJudgeRequest request) {
        return UUID.nameUUIDFromBytes(request.key().getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String batch(String status) {
        boolean ended = "ended".equals(status);
        return """
                {"id": "%s", "type": "message_batch", "processing_status": "%s",
                 "request_counts": {"processing": 0, "succeeded": 1, "errored": 0, "canceled": 0, "expired": 0},
                 "created_at": "2026-12-12T08:00:00Z", "expires_at": "2026-12-13T08:00:00Z",
                 "ended_at": %s, "archived_at": null, "cancel_initiated_at": null, "results_url": %s}
                """.formatted(BATCH_ID, status, ended ? "\"2026-12-12T08:03:00Z\"" : "null",
                ended ? "\"" + WIREMOCK.baseUrl() + BATCHES + "/" + BATCH_ID + "/results\"" : "null")
                .replace("\n", " ");
    }

    private static String succeeded(String customId, String model, String text, int input, int output,
                                    int cacheRead) {
        String escaped = text.replace("\\", "\\\\").replace("\"", "\\\"");
        return """
                {"custom_id": "%s", "result": {"type": "succeeded", "message": {"id": "msg_%s", "type": "message", \
                "role": "assistant", "model": "%s", "content": [{"type": "text", "text": "%s"}], \
                "stop_reason": "end_turn", "stop_sequence": null, "usage": {"input_tokens": %d, "output_tokens": %d, \
                "cache_creation_input_tokens": 0, "cache_read_input_tokens": %d}}}}""".formatted(customId, customId,
                model, escaped, input, output, cacheRead);
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder results(String lines) {
        return aResponse().withHeader("Content-Type", "application/binary").withBody(lines + "\n");
    }

    private void stubBatch(String lines) {
        WIREMOCK.stubFor(post(urlPathEqualTo(BATCHES)).willReturn(okJson(batch("in_progress"))));
        WIREMOCK.stubFor(get(urlPathEqualTo(BATCHES + "/" + BATCH_ID)).inScenario("poll").whenScenarioStateIs(STARTED)
                .willReturn(okJson(batch("in_progress"))).willSetStateTo("ended"));
        WIREMOCK.stubFor(get(urlPathEqualTo(BATCHES + "/" + BATCH_ID)).inScenario("poll").whenScenarioStateIs("ended")
                .willReturn(okJson(batch("ended"))));
        WIREMOCK.stubFor(get(urlPathMatching(BATCHES + "/" + BATCH_ID + "/results")).willReturn(results(lines)));
    }
}
