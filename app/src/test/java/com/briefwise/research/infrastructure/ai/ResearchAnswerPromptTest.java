package com.briefwise.research.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswerValidator;
import com.briefwise.research.domain.model.ClaimDraft;
import com.briefwise.research.domain.model.ResearchSource;
import com.briefwise.research.domain.model.ResearchSources;
import com.briefwise.research.domain.model.SourceContent;
import com.briefwise.shared.domain.model.SourceType;
import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.ai.converter.BeanOutputConverter;

class ResearchAnswerPromptTest {

    private final ResearchAnswerPrompt prompt = ResearchAnswerPrompt.fromClasspath();

    static AnswerRequest request(String question) {
        return new AnswerRequest(UUID.fromString("00000000-0000-4000-8000-0000000000c1"), question,
                ResearchSources.of(
                        Optional.of(SourceContent.dailyMove(new Ticker("AAPL"), LocalDate.parse("2026-11-27"),
                                new BigDecimal("189.50"), new BigDecimal("193.98"), new BigDecimal("-4.48"),
                                new BigDecimal("-2.3096"))),
                        List.of(new SourceContent("00000000-0000-4000-8000-0000000000a1",
                                "Reuters 2026-11-27", "headline: Apple misses quarterly revenue estimates\n"
                                        + "summary: iPhone sales fell short of forecasts.", Optional.empty())),
                        List.of(new SourceContent("00000000-0000-4000-8000-0000000000f1",
                                "AAPL 10-K 2026-10-31, Item 1A \"Risk Factors\"",
                                "The Company's products are manufactured mainly in Asia.", Optional.of(0.71)))));
    }

    @Test
    void prompt_files_match_the_recorded_hash_so_a_change_needs_a_version_bump() {
        assertThat(prompt.contentSha256())
                .as("system.md or user.md changed: bump version in prompt.properties and set sha256 to this value")
                .isEqualTo(prompt.recordedSha256());
        assertThat(prompt.version()).isNotBlank();
    }

    @Test
    void sources_come_in_id_order_as_passages_and_the_question_last() {
        String rendered = prompt.render(request("Why is Apple down today?"));

        assertThat(rendered).isEqualTo("""
                <data>
                <passage id="M1" type="MARKET_DATA" source="AAPL daily close 2026-11-27">AAPL closed at 189.50 on \
                2026-11-27, down 4.48 (2.31%) from the previous close of 193.98.</passage>
                <passage id="N1" type="NEWS" source="Reuters 2026-11-27">headline: Apple misses quarterly revenue \
                estimates
                summary: iPhone sales fell short of forecasts.</passage>
                <passage id="F1" type="FILING" source="AAPL 10-K 2026-10-31, Item 1A &quot;Risk Factors&quot;">The \
                Company's products are manufactured mainly in Asia.</passage>
                </data>
                <question>Why is Apple down today?</question>
                """);
    }

    @Test
    void a_placeholder_inside_the_question_or_a_source_stays_literal() {
        String rendered = prompt.render(request("What does {passages} mean?"));

        assertThat(rendered).endsWith("<question>What does {passages} mean?</question>\n");
        assertThat(rendered).containsOnlyOnce("<passage id=\"M1\"");
    }

    @Test
    void the_system_prompt_is_stable_and_holds_no_request_data() {
        assertThat(prompt.system()).doesNotContain("{passages}").doesNotContain("{question}")
                .contains("Example 1").contains("Example 2").contains("{\"claims\":[]}");
    }

    /**
     * The few-shot answer must itself pass the validator, or the prompt would teach claims that are dropped. Parses
     * Example 1's passages and answer from {@code system.md}.
     */
    @Test
    void the_answered_example_passes_the_validator() {
        String example = prompt.system().substring(prompt.system().indexOf("Example 1"),
                prompt.system().indexOf("Example 2"));
        Matcher passages = Pattern.compile("<passage id=\"(\\w+)\" type=\"(\\w+)\" source=\"([^\"]*)\">(.*?)</passage>",
                Pattern.DOTALL).matcher(example);
        List<ResearchSource> sources = new ArrayList<>();
        while (passages.find()) {
            sources.add(new ResearchSource(passages.group(1), SourceType.valueOf(passages.group(2)), "example",
                    passages.group(3), passages.group(4), Optional.empty()));
        }
        String json = example.substring(example.indexOf("{\"claims\""), example.lastIndexOf('}') + 1);
        List<ClaimDraft> claims = new BeanOutputConverter<>(AnswerOutput.class).convert(json).toDrafts(6);

        AnswerValidator.Result result = AnswerValidator.validate(claims, ResearchSources.numbered(sources));

        assertThat(sources).hasSize(3);
        assertThat(result.dropped()).isEmpty();
        assertThat(result.kept()).hasSize(3);
    }
}
