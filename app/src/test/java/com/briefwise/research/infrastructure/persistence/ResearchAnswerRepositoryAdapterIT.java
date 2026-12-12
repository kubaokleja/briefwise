package com.briefwise.research.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.domain.model.Claim;
import com.briefwise.research.domain.model.ClaimDraft;
import com.briefwise.research.domain.model.Confidence;
import com.briefwise.research.domain.model.DroppedClaim;
import com.briefwise.research.domain.model.ResearchAnswer;
import com.briefwise.research.domain.model.ResearchAnswer.Generation;
import com.briefwise.research.domain.model.ResearchAnswer.Status;
import com.briefwise.research.domain.model.ResearchSource;
import com.briefwise.research.domain.port.ResearchAnswerRepository;
import com.briefwise.shared.domain.model.SourceType;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** {@code research_answers} (V21): JSONB round trip of every field, write once, and the invariant checks in SQL. */
class ResearchAnswerRepositoryAdapterIT extends AbstractIntegrationTest {

    private static final Instant AT = Instant.parse("2026-11-30T09:15:00.123456Z");

    @Autowired
    ResearchAnswerRepository repository;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM research_answers");
    }

    private static ResearchAnswer answered() {
        List<ResearchSource> sources = List.of(
                new ResearchSource("M1", SourceType.MARKET_DATA, "AAPL:2026-11-27", "AAPL daily close 2026-11-27",
                        "AAPL closed at 189.50 on 2026-11-27, down 4.48 (2.31%).", Optional.empty()),
                new ResearchSource("F1", SourceType.FILING, UUID.randomUUID().toString(),
                        "AAPL 10-K 2026-10-31, Item 1A \"Risk Factors\"", "Products are made \"mainly\" in Asia.",
                        Optional.of(0.7134), Optional.of("https://www.sec.gov/Archives/edgar/data/320193/a.htm")));
        return new ResearchAnswer(UUID.randomUUID(), "Why is Apple down?",
                List.of(new Ticker("AAPL"), new Ticker("MSFT")), Status.ANSWERED,
                List.of(new Claim("Apple fell 2.31%.", List.of("M1"), "down 4.48 (2.31%)")),
                List.of(new DroppedClaim(new ClaimDraft("Apple cut guidance.", List.of("F9"), "cut guidance"),
                        DroppedClaim.Reason.UNKNOWN_SOURCE, "F9")),
                sources, Optional.of(Confidence.MEDIUM), Optional.empty(), false,
                Optional.of(new Generation("claude-haiku-5-5", "v1", Optional.of(UUID.randomUUID()))), AT);
    }

    private static ResearchAnswer refused() {
        return new ResearchAnswer(UUID.randomUUID(), "Will Apple recover?", List.of(), Status.REFUSED, List.of(),
                List.of(), List.of(), Optional.empty(), Optional.of("NO_FORECAST"), false, Optional.empty(), AT);
    }

    @Test
    void an_answer_round_trips_with_every_field() {
        ResearchAnswer answer = answered();

        repository.save(answer);

        assertThat(repository.findById(answer.id())).contains(answer);
    }

    @Test
    void a_refusal_without_model_tickers_or_sources_round_trips() {
        ResearchAnswer answer = refused();

        repository.save(answer);

        assertThat(repository.findById(answer.id())).contains(answer);
    }

    @Test
    void a_replayed_fallback_keeps_its_model_without_a_log_row() {
        ResearchAnswer answer = new ResearchAnswer(UUID.randomUUID(), "Why is Apple down?",
                List.of(new Ticker("AAPL")), Status.NO_ANSWER, List.of(), List.of(), List.of(), Optional.empty(),
                Optional.empty(), true, Optional.of(new Generation("claude-haiku-5-5", "v1", Optional.empty())), AT);

        repository.save(answer);

        assertThat(repository.findById(answer.id())).contains(answer);
    }

    @Test
    void an_answer_is_written_once() {
        ResearchAnswer answer = answered();
        repository.save(answer);

        assertThatThrownBy(() -> repository.save(answer)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void an_unknown_id_is_empty() {
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void the_table_rejects_rows_that_break_the_domain_invariants() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO research_answers (id, question, tickers, status, is_fallback)
                VALUES (gen_random_uuid(), 'q', '{}', 'ANSWERED', false)"""))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO research_answers (id, question, tickers, status, is_fallback)
                VALUES (gen_random_uuid(), 'q', '{}', 'REFUSED', false)"""))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO research_answers (id, question, tickers, status, is_fallback, model)
                VALUES (gen_random_uuid(), 'q', '{}', 'NO_ANSWER', false, 'm')"""))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
