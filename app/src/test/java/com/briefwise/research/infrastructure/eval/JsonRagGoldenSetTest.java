package com.briefwise.research.infrastructure.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.RagGoldenCase;
import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.shared.domain.model.Ticker;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The golden-set adapter on the committed file and on broken ones (content rules: {@code RagGoldenSetTest}). */
class JsonRagGoldenSetTest {

    @TempDir
    Path dir;

    @Test
    void reads_the_committed_golden_set() {
        List<RagGoldenCase> cases = new JsonRagGoldenSet(
                new ResearchEvalProperties("../evals/rag_golden.json", "unused", false, LocalDate.parse("2026-11-29"))).load();

        assertThat(cases).hasSize(45);
        RagGoldenCase multi = cases.stream().filter(c -> c.id().equals("multi-01")).findFirst().orElseThrow();
        assertThat(multi.kind()).isEqualTo(Kind.MULTI_TICKER);
        assertThat(multi.tickers()).containsExactlyInAnyOrder(new Ticker("AAPL"), new Ticker("NVDA"));
        assertThat(multi.anchors()).hasSize(2);
        assertThat(cases).filteredOn(c -> !c.answerable()).hasSize(7);
    }

    @Test
    void another_format_version_is_refused() throws IOException {
        assertThatThrownBy(() -> load("{\"formatVersion\": 2, \"cases\": []}"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("format version 2");
    }

    @Test
    void duplicate_ids_and_inconsistent_cases_are_refused() throws IOException {
        String unanswerable = "{\"id\":\"x\",\"question\":\"q?\",\"kind\":\"UNANSWERABLE\",\"tickers\":[],\"anchors\":[]}";
        assertThatThrownBy(() -> load("{\"formatVersion\":1,\"cases\":[" + unanswerable + "," + unanswerable + "]}"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("duplicate case id x");
        assertThatThrownBy(() -> load("{\"formatVersion\":1,\"cases\":[{\"id\":\"y\",\"question\":\"q?\","
                + "\"kind\":\"ANSWERABLE\",\"tickers\":[\"AAPL\"],\"anchors\":[]}]}"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("invalid case y");
    }

    private List<RagGoldenCase> load(String json) throws IOException {
        Path file = dir.resolve("golden.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return new JsonRagGoldenSet(new ResearchEvalProperties(file.toString(), "unused", false, LocalDate.parse("2026-11-29"))).load();
    }
}
