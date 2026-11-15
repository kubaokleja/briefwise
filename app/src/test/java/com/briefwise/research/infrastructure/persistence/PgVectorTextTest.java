package com.briefwise.research.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.Embedding;
import org.junit.jupiter.api.Test;

class PgVectorTextTest {

    @Test
    void format_and_parse_round_trip_exactly() {
        Embedding embedding = new Embedding(new float[] {0.1f, -2.5f, 1e-7f, Float.MIN_VALUE, 0f});

        String text = PgVectorText.format(embedding);

        assertThat(text).isEqualTo("[0.1,-2.5,1.0E-7,1.4E-45,0.0]");
        assertThat(PgVectorText.parse(text)).isEqualTo(embedding);
        assertThat(PgVectorText.parse("[0.25,-1,3e-05]")).isEqualTo(new Embedding(new float[] {0.25f, -1f, 3e-5f}));
    }

    @Test
    void a_value_that_is_not_a_vector_is_rejected() {
        assertThatThrownBy(() -> PgVectorText.parse("0.1,0.2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> PgVectorText.parse("[]")).isInstanceOf(IllegalStateException.class);
    }
}
