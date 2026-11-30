package com.briefwise.research.application;

import com.briefwise.research.domain.model.AnchorResolver;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.RagGoldenCase;
import com.briefwise.research.domain.model.RagGoldenCase.Anchor;
import com.briefwise.research.domain.model.RagGoldenFingerprint;
import com.briefwise.research.domain.model.RetrievalCaseResult;
import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import com.briefwise.research.domain.model.RetrievalCaseResult.Passage;
import com.briefwise.research.domain.model.RetrievalEvalResult;
import com.briefwise.research.domain.model.RetrievalGate;
import com.briefwise.research.domain.model.RetrievalMetrics;
import com.briefwise.research.domain.model.RetrievalMetrics.Scores;
import com.briefwise.research.domain.model.RetrievalAsOf;
import com.briefwise.research.domain.model.RetrievalReport;
import com.briefwise.research.domain.model.RewrittenQuery;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.model.VectorScan;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.research.domain.port.RagGoldenSet;
import com.briefwise.research.domain.port.RetrievalEvals;
import com.briefwise.research.domain.port.RetrievalReports;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The retrieval eval (ADR 0034, 0035, 0036, 0037). Per golden question: embed once, then search the top 10 with
 * every search method (vector, keyword, hybrid), with query rewriting off and on (as of the fixed
 * {@link RetrievalAsOf}), in both filter modes (unfiltered; filtered by the case's tickers), with the index and with
 * an exact vector side, score the index result against the resolved anchors, and measure how much of the exact top 5
 * the index found. The configured method and rewrite setting are gated, the others are the comparison. No LLM;
 * with replayed query vectors no model at all, so the run costs 0 and is deterministic. Uses the
 * {@link ChunkRetriever} directly, not {@code FilingSearch}: one embedding per question instead of one per search.
 * <p>
 * Anchors are resolved against the chunks of the configured chunker version and model before any search: an anchor
 * that matches no chunk fails the run (a data error, never a silent miss).
 */
@Service
class RetrievalEvalService implements RetrievalEvals {

    private static final Logger log = LoggerFactory.getLogger(RetrievalEvalService.class);

    private final RagGoldenSet golden;
    private final QueryEmbedder embedder;
    private final ChunkRetriever search;
    private final ChunkRepository chunks;
    private final Chunker chunker;
    private final RetrievalReports reports;
    private final RetrievalGate gate;
    private final RetrievalAsOf asOf;
    private final Clock clock;

    RetrievalEvalService(RagGoldenSet golden, QueryEmbedder embedder, ChunkRetriever search, ChunkRepository chunks,
                         Chunker chunker, RetrievalReports reports, RetrievalGate gate, RetrievalAsOf asOf,
                         Clock clock) {
        this.golden = golden;
        this.embedder = embedder;
        this.search = search;
        this.chunks = chunks;
        this.chunker = chunker;
        this.reports = reports;
        this.gate = gate;
        this.asOf = asOf;
        this.clock = clock;
    }

    @Override
    public RetrievalEvalResult evaluate() {
        List<RagGoldenCase> cases = golden.load();
        String model = embedder.model();
        String version = chunker.version();
        if (chunks.total(version, model) == 0) {
            throw new IllegalStateException("No chunks of model " + model + " and chunker " + version
                    + " are stored: run the filing-ingest job first (snapshot sources load them without a model)");
        }
        Map<Anchor, AnchorResolver.Resolved> anchors = AnchorResolver.resolve(cases,
                (accessionNo, itemId) -> chunks.sectionChunks(accessionNo, itemId, version, model));

        List<RetrievalCaseResult> results = new ArrayList<>();
        for (RagGoldenCase c : cases) {
            Embedding vector = embedder.embed(c.question());
            List<Set<UUID>> relevant = AnchorResolver.groups(c, anchors);   // one group per company
            for (Mode mode : Mode.values()) {
                SearchQuery query = SearchQuery.of(c.question(), RetrievalMetrics.RANK_K);
                if (mode == Mode.FILTERED) {
                    query = query.withTickers(c.tickers());   // none (a company outside the corpus): no filter
                }
                for (boolean rewrite : new boolean[] {false, true}) {
                    RewrittenQuery rewritten = rewrite
                            ? search.rewrite(query, asOf.date()) : RewrittenQuery.none(query);
                    for (SearchMode method : SearchMode.values()) {
                        ChunkRetriever.Retrieval ann = search.retrieve(rewritten, vector, model, method,
                                VectorScan.ANN);
                        ChunkRetriever.Retrieval exact = method == SearchMode.KEYWORD
                                ? ann   // no vector side: nothing approximate to measure
                                : search.retrieve(rewritten, vector, model, method, VectorScan.EXACT);
                        results.add(result(c, method, rewrite, rewritten, mode, ann, exact.hits(), relevant));
                    }
                }
            }
        }

        RetrievalReport report = RetrievalReport.of(model, version, embedder.live() ? "live" : "replay",
                search.policy().defaultMode(), search.policy().rewrite(), RagGoldenFingerprint.of(cases),
                clock.instant(), results);
        RetrievalGate.Result verdict = gate.check(report.asBaseline(), reports.baseline());
        reports.write(report, verdict);
        log.info("Retrieval eval {} ({}): {} ({} cases, {} misses filtered)", verdict.verdict(), report.label(),
                verdict.message(), cases.size(), report.misses(Mode.FILTERED).size());
        return new RetrievalEvalResult(report, verdict);
    }

    private static RetrievalCaseResult result(RagGoldenCase c, SearchMode method, boolean rewrite,
                                              RewrittenQuery rewritten, Mode mode, ChunkRetriever.Retrieval retrieval,
                                              List<SearchHit> exact, List<Set<UUID>> relevant) {
        List<SearchHit> ann = retrieval.hits();
        List<UUID> annIds = ann.stream().map(SearchHit::chunkId).toList();
        List<UUID> exactIds = exact.stream().map(SearchHit::chunkId).toList();
        Optional<Scores> scores = c.answerable()
                ? Optional.of(RetrievalMetrics.score(annIds, relevant)) : Optional.empty();
        Set<UUID> anyRelevant = new HashSet<>();
        relevant.forEach(anyRelevant::addAll);
        List<Passage> top5 = ann.stream().limit(RetrievalMetrics.RECALL_K)
                .map(h -> new Passage(h.accessionNo().value(), h.itemId(), h.ordinal(), h.similarity(),
                        anyRelevant.contains(h.chunkId())))
                .toList();
        Optional<String> applied = rewritten.describe()
                .map(d -> retrieval.fellBack() ? d + "; no hits, fell back" : d);
        return new RetrievalCaseResult(c.id(), c.kind(), method, rewrite, mode, c.question(), applied, scores,
                RetrievalMetrics.overlap(annIds, exactIds, RetrievalMetrics.RECALL_K),
                ann.stream().findFirst().map(SearchHit::similarity), top5);
    }
}
