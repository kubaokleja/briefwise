package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.SourceType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * The numbered sources of one research answer, in prompt order: the move, then news, then filings (ADR 0038, A2).
 * Ids are assigned here, so they are stable for a given input and the model can only cite ids that exist.
 */
public final class ResearchSources {

    /** At most this many filing passages (DESIGN 12). */
    public static final int MAX_FILINGS = 5;

    /** At most this many news items. */
    public static final int MAX_NEWS = 3;

    private final Map<String, ResearchSource> byId;

    private ResearchSources(List<ResearchSource> sources) {
        Map<String, ResearchSource> map = new LinkedHashMap<>();
        sources.forEach(s -> map.put(s.id(), s));
        this.byId = map;
    }

    /**
     * Numbers the sources: {@code M1}, {@code N1..N3}, {@code F1..F5}, in that order.
     *
     * @throws IllegalArgumentException if there are more news items or filing passages than allowed
     */
    public static ResearchSources of(Optional<SourceContent> move, List<SourceContent> news,
                                     List<SourceContent> filings) {
        if (news.size() > MAX_NEWS) {
            throw new IllegalArgumentException("At most " + MAX_NEWS + " news items: " + news.size());
        }
        if (filings.size() > MAX_FILINGS) {
            throw new IllegalArgumentException("At most " + MAX_FILINGS + " filing passages: " + filings.size());
        }
        List<ResearchSource> sources = new ArrayList<>();
        move.ifPresent(m -> sources.add(numbered(SourceType.MARKET_DATA, 1, m)));
        for (int i = 0; i < news.size(); i++) {
            sources.add(numbered(SourceType.NEWS, i + 1, news.get(i)));
        }
        for (int i = 0; i < filings.size(); i++) {
            sources.add(numbered(SourceType.FILING, i + 1, filings.get(i)));
        }
        return new ResearchSources(sources);
    }

    /** Sources already numbered, e.g. reloaded from storage. */
    public static ResearchSources numbered(List<ResearchSource> sources) {
        long distinct = sources.stream().map(ResearchSource::id).distinct().count();
        if (distinct != sources.size()) {
            throw new IllegalArgumentException("Source ids must be unique");
        }
        return new ResearchSources(sources);
    }

    private static ResearchSource numbered(SourceType type, int n, SourceContent c) {
        return new ResearchSource(String.valueOf(ResearchSource.prefix(type)) + n, type, c.sourceRef(), c.label(),
                c.text(), c.similarity(), c.url());
    }

    public List<ResearchSource> all() {
        return List.copyOf(byId.values());
    }

    public Optional<ResearchSource> byId(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }

    /** The best retrieval similarity among the filing passages; empty if there are none. */
    public OptionalDouble topSimilarity() {
        return byId.values().stream().flatMap(s -> s.similarity().stream()).mapToDouble(Double::doubleValue).max();
    }
}
