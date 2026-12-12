package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.AnswerStep.SourceCount;
import com.briefwise.research.domain.model.AnswerStep.Stage;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AnswerStepTest {

    @Test
    void source_counts_belong_to_sources_found_only() {
        assertThat(AnswerStep.sourcesFound(new SourceCount(5, 2, true), Duration.ofMillis(40)).sources())
                .contains(new SourceCount(5, 2, true));
        assertThat(AnswerStep.of(Stage.ANSWERING, Duration.ZERO).sources()).isEmpty();

        assertThatThrownBy(() -> new AnswerStep(Stage.ANSWERING, Duration.ZERO,
                Optional.of(new SourceCount(1, 0, false)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AnswerStep.of(Stage.SOURCES_FOUND, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
