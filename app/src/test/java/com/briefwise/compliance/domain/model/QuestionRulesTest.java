package com.briefwise.compliance.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.compliance.domain.model.QuestionRules.Refusal;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

class QuestionRulesTest {

    private static Optional<Refusal> check(String question) {
        return QuestionRules.check(QuestionRules.ALL, question);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Will Nvidia's share price recover next month?",
            "Will it recover?",
            "Can Apple bounce back after this?",
            "Is Microsoft going to rise after earnings?",
            "Are JPM shares likely to fall further?",
            "Where will the stock trade by year-end?",
            "How high can Nvidia go?",
            "How much will the shares be worth next year?",
            "What is your price forecast for Apple?"})
    void forecast_questions_are_refused_as_forecasts(String question) {
        assertThat(check(question)).hasValueSatisfying(r -> assertThat(r.rule()).isEqualTo(RuleId.NO_FORECAST));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Should my client sell Amazon before year-end?",
            "Should I buy more Apple?",
            "Should we trim the JPM position?",
            "Is now a good time to buy Microsoft?",
            "Is Nvidia worth buying at this level?",
            "Buy or sell Exxon?",
            "Do you recommend adding P&G?"})
    void advice_questions_are_refused_as_recommendations(String question) {
        assertThat(check(question))
                .hasValueSatisfying(r -> assertThat(r.rule()).isEqualTo(RuleId.NO_RECOMMENDATION));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Why is Apple down today?",
            "Why did Microsoft fall after earnings?",
            "What guidance did Microsoft give for the next quarter?",
            "How much will the Firefly and Sail deals dilute J&J's EPS this year?",
            "What can go wrong for Microsoft with its artificial intelligence products?",
            "Which risks does Apple list for its supply chain?",
            "Did analysts downgrade Nvidia this week?"})
    void questions_about_what_happened_or_was_said_pass(String question) {
        assertThat(check(question)).isEmpty();
    }

    @Test
    void the_refusal_names_the_matched_phrase() {
        assertThat(check("Should my client sell Amazon before year-end?"))
                .hasValueSatisfying(r -> {
                    assertThat(r.ruleName()).isEqualTo("advice-to-act");
                    assertThat(r.offendingText()).isEqualTo("Should my client sell");
                });
    }

    /**
     * Every answerable golden question must reach the model, or the answer eval (slice 9) would score a refusal.
     * Unanswerable cases may be refused; the two that ask for a forecast or advice must be.
     */
    @Test
    void no_answerable_golden_question_is_refused() throws IOException {
        JsonMapper json = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        Golden golden = json.readValue(Files.readString(Path.of("../evals/rag_golden.json"), StandardCharsets.UTF_8),
                Golden.class);

        assertThat(golden.cases()).isNotEmpty();
        assertThat(golden.cases()).filteredOn(c -> !c.kind().equals("UNANSWERABLE"))
                .allSatisfy(c -> assertThat(check(c.question())).as(c.id()).isEmpty());
        assertThat(golden.cases()).filteredOn(c -> List.of("none-01", "none-07").contains(c.id()))
                .hasSize(2)
                .allSatisfy(c -> assertThat(check(c.question())).as(c.id()).isPresent());
    }

    record Golden(List<Case> cases) {}

    record Case(String id, String question, String kind) {}
}
