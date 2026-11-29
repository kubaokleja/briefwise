package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.RagGoldenCase.Anchor;
import com.briefwise.shared.domain.model.Ticker;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

/**
 * Turns golden-set anchors into the chunk ids that count as relevant (ADR 0034), at eval time: anchors name a section
 * and a verbatim span, chunk ids change with every re-chunking. A chunk is relevant for an anchor if its text contains
 * the span after {@link #normalise}; with overlap a span can sit in two neighbouring chunks, and both count (as one
 * anchor). An anchor that no chunk contains is a data error, not a miss: the whole run fails and lists them all.
 * {@link #groups} then merges a case's anchors per company: the metrics score groups, not single anchors.
 */
public final class AnchorResolver {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private AnchorResolver() {
    }

    /** NFC and collapsed whitespace, case kept: the span rule of ADR 0034 (also used by {@code RagGoldenSetTest}). */
    public static String normalise(String text) {
        return WHITESPACE.matcher(Normalizer.normalize(text, Normalizer.Form.NFC)).replaceAll(" ").strip();
    }

    /** An anchor's company (the filer of its section) and the chunks that contain its span. */
    public record Resolved(Ticker ticker, Set<UUID> chunkIds) {
    }

    /**
     * @param chunksOf the stored chunks of a section, by accession and item id (empty if the section has none)
     * @return the company and relevant chunk ids of every anchor, in the order given
     * @throws UnresolvedAnchorsException if any anchor matches no chunk
     */
    public static Map<Anchor, Resolved> resolve(List<RagGoldenCase> cases,
                                                BiFunction<AccessionNo, String, List<SectionChunk>> chunksOf) {
        Map<Anchor, Resolved> resolved = new LinkedHashMap<>();
        List<String> unresolved = new ArrayList<>();
        for (RagGoldenCase c : cases) {
            for (Anchor anchor : c.anchors()) {
                if (resolved.containsKey(anchor)) {
                    continue;
                }
                String span = normalise(anchor.span());
                Set<UUID> ids = new LinkedHashSet<>();
                Ticker ticker = null;
                for (SectionChunk chunk : chunksOf.apply(anchor.accessionNo(), anchor.itemId())) {
                    if (normalise(chunk.text()).contains(span)) {
                        ids.add(chunk.id());
                        ticker = chunk.ticker();
                    }
                }
                if (ids.isEmpty()) {
                    unresolved.add(c.id() + ": " + anchor.accessionNo() + " " + anchor.itemId() + " \""
                            + abbreviate(anchor.span()) + "\"");
                    continue;
                }
                resolved.put(anchor, new Resolved(ticker, Set.copyOf(ids)));
            }
        }
        if (!unresolved.isEmpty()) {
            throw new UnresolvedAnchorsException(unresolved);
        }
        return resolved;
    }

    /**
     * The relevance groups of a case (ADR 0034 update): anchors of the same company are alternatives for one required
     * group (any of their chunks counts), and every company the case's anchors name is its own group. Groups in the
     * order their first anchor appears.
     */
    public static List<Set<UUID>> groups(RagGoldenCase c, Map<Anchor, Resolved> resolved) {
        Map<Ticker, Set<UUID>> byCompany = new LinkedHashMap<>();
        for (Anchor anchor : c.anchors()) {
            Resolved r = resolved.get(anchor);
            byCompany.computeIfAbsent(r.ticker(), t -> new LinkedHashSet<>()).addAll(r.chunkIds());
        }
        return byCompany.values().stream().map(Set::copyOf).toList();
    }

    private static String abbreviate(String span) {
        return span.length() <= 60 ? span : span.substring(0, 57) + "...";
    }

    /**
     * Anchors whose span is in no stored chunk: the section is missing (not ingested, flagged by the injection screen)
     * or the span crosses a chunk boundary after a re-chunking.
     */
    public static class UnresolvedAnchorsException extends IllegalStateException {

        private final List<String> anchors;

        public UnresolvedAnchorsException(List<String> anchors) {
            super(anchors.size() + " golden anchor(s) match no stored chunk (filings not ingested, or a span split by "
                    + "re-chunking): " + String.join("; ", anchors));
            this.anchors = List.copyOf(anchors);
        }

        public List<String> anchors() {
            return anchors;
        }
    }
}
