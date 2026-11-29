package com.briefwise.research.infrastructure.eval;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.RagGoldenCase;
import com.briefwise.research.domain.port.RagGoldenSet;
import com.briefwise.shared.domain.model.Ticker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads {@code evals/rag_golden.json} (ADR 0034, format version 1). The content rules (spans found in the snapshot,
 * no copied wording, case mix) are checked by {@code RagGoldenSetTest} on every build; this adapter checks only what
 * it needs to read the file: version, unique ids, valid kinds, tickers and accession numbers.
 */
@Component
class JsonRagGoldenSet implements RagGoldenSet {

    static final int FORMAT_VERSION = 1;
    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();   // e.g. "note"

    private final Path file;

    JsonRagGoldenSet(ResearchEvalProperties properties) {
        this.file = Path.of(properties.goldenPath());
    }

    @Override
    public List<RagGoldenCase> load() {
        File golden;
        try {
            golden = JSON.readValue(Files.readString(file, StandardCharsets.UTF_8), File.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the RAG golden set " + file.toAbsolutePath(), e);
        } catch (JacksonException e) {
            throw new IllegalStateException("Malformed RAG golden set " + file + ": " + e.getOriginalMessage(), e);
        }
        if (golden.formatVersion() != FORMAT_VERSION || golden.cases() == null) {
            throw new IllegalStateException(file + ": format version " + golden.formatVersion() + ", expected "
                    + FORMAT_VERSION);
        }
        Set<String> ids = new HashSet<>();
        return golden.cases().stream().map(c -> {
            if (!ids.add(c.id())) {
                throw new IllegalStateException(file + ": duplicate case id " + c.id());
            }
            return toCase(c);
        }).toList();
    }

    private RagGoldenCase toCase(Case c) {
        try {
            return new RagGoldenCase(c.id(), c.question(), RagGoldenCase.Kind.valueOf(c.kind()),
                    c.tickers() == null ? Set.of() : Set.copyOf(c.tickers().stream().map(Ticker::new).toList()),
                    c.anchors() == null ? List.of() : c.anchors().stream()
                            .map(a -> new RagGoldenCase.Anchor(new AccessionNo(a.accessionNo()), a.itemId(), a.span()))
                            .toList());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalStateException(file + ": invalid case " + c.id() + ": " + e.getMessage(), e);
        }
    }

    record File(int formatVersion, List<Case> cases) {
    }

    record Case(String id, String question, String kind, List<String> tickers, List<Anchor> anchors) {
    }

    record Anchor(String accessionNo, String itemId, String span) {
    }
}
