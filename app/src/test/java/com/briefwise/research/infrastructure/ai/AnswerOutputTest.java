package com.briefwise.research.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.ClaimDraft;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.converter.BeanOutputConverter;

class AnswerOutputTest {

    private final BeanOutputConverter<AnswerOutput> converter = new BeanOutputConverter<>(AnswerOutput.class);

    @Test
    void schema_requires_claims_with_text_source_ids_and_quote() {
        String schema = converter.getJsonSchema();

        assertThat(schema).contains("\"claims\"").contains("\"text\"").contains("\"sourceIds\"")
                .contains("\"quote\"").contains("copied word for word");
    }

    @Test
    void claims_map_to_drafts_in_order_without_judging_their_content() {
        AnswerOutput output = converter.convert("""
                {"claims": [{"text": " Apple fell. ", "sourceIds": ["M1", "M1"], "quote": "closed at 189.50"},
                            {"text": "Made up.", "sourceIds": ["F9"], "quote": "x"}]}""");

        assertThat(output.toDrafts(6)).containsExactly(
                new ClaimDraft("Apple fell.", List.of("M1"), "closed at 189.50"),
                new ClaimDraft("Made up.", List.of("F9"), "x"));
    }

    @Test
    void an_empty_claims_list_is_valid_i_dont_know() {
        assertThat(converter.convert("{\"claims\": []}").toDrafts(6)).isEmpty();
    }

    @Test
    void a_missing_list_a_null_claim_or_too_many_claims_is_invalid_output() {
        assertThatThrownBy(() -> converter.convert("{}").toDrafts(6)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AnswerOutput(Collections.singletonList(null)).toDrafts(6))
                .isInstanceOf(IllegalArgumentException.class);
        AnswerOutput.ClaimOutput claim = new AnswerOutput.ClaimOutput("t", List.of("M1"), "q");
        assertThatThrownBy(() -> new AnswerOutput(Collections.nCopies(7, claim)).toDrafts(6))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
