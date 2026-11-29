package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class QueryEmbeddingKeyTest {

    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final String PREFIX = "search_query: ";

    @Test
    void whitespace_and_unicode_form_do_not_change_the_key() {
        QueryEmbeddingKey key = QueryEmbeddingKey.of(MODEL, PREFIX, "Why is Nestlé down?");

        assertThat(QueryEmbeddingKey.of(MODEL, PREFIX, "  Why is\tNestlé   down?\n")).isEqualTo(key);
        assertThat(key.hash()).matches("[0-9a-f]{64}");
    }

    @Test
    void case_model_and_prefix_are_part_of_the_key() {
        QueryEmbeddingKey key = QueryEmbeddingKey.of(MODEL, PREFIX, "Why is JPM down?");

        assertThat(QueryEmbeddingKey.of(MODEL, PREFIX, "why is jpm down?")).isNotEqualTo(key);
        assertThat(QueryEmbeddingKey.of("embeddinggemma-2", PREFIX, "Why is JPM down?")).isNotEqualTo(key);
        assertThat(QueryEmbeddingKey.of(MODEL, "", "Why is JPM down?")).isNotEqualTo(key);
    }

    @Test
    void the_separator_keeps_parts_apart() {
        assertThat(QueryEmbeddingKey.of("ab", "c", "q")).isNotEqualTo(QueryEmbeddingKey.of("a", "bc", "q"));
    }

    @Test
    void prompt_version_fits_the_generation_log_column() {
        assertThat(QueryEmbeddingKey.promptVersion("search_query: ")).isEqualTo("search_query:");
        assertThat(QueryEmbeddingKey.promptVersion("")).isEqualTo("no-prefix");
        String instruction = "Instruct: Given a question, retrieve filing passages that answer it\nQuery: ";
        assertThat(QueryEmbeddingKey.promptVersion(instruction)).matches("prefix-[0-9a-f]{12}").hasSizeLessThan(33);
    }

    @Test
    void a_malformed_hash_is_rejected() {
        assertThatThrownBy(() -> new QueryEmbeddingKey("ABC")).isInstanceOf(IllegalArgumentException.class);
    }
}
