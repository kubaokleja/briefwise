package com.briefwise.research.application;

import com.briefwise.research.domain.model.AnchorResolver;
import com.briefwise.research.domain.model.AnswerCaseResult;
import com.briefwise.research.domain.model.AnswerEvalBaseline;
import com.briefwise.research.domain.model.AnswerEvalGate;
import com.briefwise.research.domain.model.AnswerEvalMetrics;
import com.briefwise.research.domain.model.AnswerEvalPolicy;
import com.briefwise.research.domain.model.AnswerEvalReport;
import com.briefwise.research.domain.model.AnswerEvalResult;
import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.model.Claim;
import com.briefwise.research.domain.model.ClaimJudgeRequest;
import com.briefwise.research.domain.model.DroppedClaim;
import com.briefwise.research.domain.model.EvalBatch;
import com.briefwise.research.domain.model.JudgeCalibration;
import com.briefwise.research.domain.model.JudgedClaim;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import com.briefwise.research.domain.model.RagGoldenCase;
import com.briefwise.research.domain.model.RagGoldenCase.Anchor;
import com.briefwise.research.domain.model.RagGoldenFingerprint;
import com.briefwise.research.domain.model.ResearchAnswer;
import com.briefwise.research.domain.model.ResearchAnswer.Status;
import com.briefwise.research.domain.model.ResearchSource;
import com.briefwise.research.domain.model.ResearchSources;
import com.briefwise.research.domain.model.RetrievalAsOf;
import com.briefwise.research.domain.model.SearchHit;
import com.briefwise.research.domain.model.SearchQuery;
import com.briefwise.research.domain.port.AnswerEvalReports;
import com.briefwise.research.domain.port.AnswerEvals;
import com.briefwise.research.domain.port.BatchAnswerer;
import com.briefwise.research.domain.port.BatchClaimJudge;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.research.domain.port.RagGoldenSet;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The end-to-end answer eval (ADR 0040). Every golden question goes through the production steps
 * ({@link AnswerAssembly}): question gate, sources (the case's company as the RM's filter when it has exactly one,
 * otherwise the rewriter's), then the answers in one batch (first attempt, no re-ask), validation and compliance. Every
 * kept claim goes to the judge in a second batch. Then the metrics, the gate (judge floors only with a calibrated
 * judge) and the reports. Eval answers are not stored as research answers; their calls are in the generation log.
 */
@Service
class AnswerEvalService implements AnswerEvals {

    private static final Logger log = LoggerFactory.getLogger(AnswerEvalService.class);

    private final RagGoldenSet golden;
    private final ChunkRepository chunks;
    private final Chunker chunker;
    private final QueryEmbedder embedder;
    private final AnswerAssembly assembly;
    private final BatchAnswerer answerer;
    private final BatchClaimJudge judge;
    private final AnswerEvalReports reports;
    private final AnswerEvalPolicy policy;
    private final RetrievalAsOf asOf;
    private final Clock clock;

    AnswerEvalService(RagGoldenSet golden, ChunkRepository chunks, Chunker chunker, QueryEmbedder embedder,
                      AnswerAssembly assembly, BatchAnswerer answerer, BatchClaimJudge judge,
                      AnswerEvalReports reports, AnswerEvalPolicy policy, RetrievalAsOf asOf, Clock clock) {
        this.golden = golden;
        this.chunks = chunks;
        this.chunker = chunker;
        this.embedder = embedder;
        this.assembly = assembly;
        this.answerer = answerer;
        this.judge = judge;
        this.reports = reports;
        this.policy = policy;
        this.asOf = asOf;
        this.clock = clock;
    }

    /** One case on its way: its answer id, the anchor chunks, and either a finished answer or a request. */
    private record Prepared(RagGoldenCase golden, UUID id, Set<String> anchorChunks, boolean anchorRetrieved,
                            List<Ticker> tickers, ResearchSources sources, Optional<ResearchAnswer> done) {
    }

    @Override
    public AnswerEvalResult evaluate() {
        List<RagGoldenCase> cases = golden.load();
        String model = embedder.model();
        String version = chunker.version();
        if (chunks.total(version, model) == 0) {
            throw new IllegalStateException("No chunks of model " + model + " and chunker " + version
                    + " are stored: run the filing-ingest job first");
        }
        Map<Anchor, AnchorResolver.Resolved> anchors = AnchorResolver.resolve(cases,
                (accessionNo, itemId) -> chunks.sectionChunks(accessionNo, itemId, version, model));
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);

        List<Prepared> prepared = cases.stream().map(c -> prepare(c, anchors, now)).toList();
        List<AnswerRequest> requests = prepared.stream().filter(p -> p.done().isEmpty())
                .map(p -> new AnswerRequest(p.id(), p.golden().question(), p.sources())).toList();
        EvalBatch.Completed<AnswererResult> answered = completed("answer", answerer.answerAll(requests));

        Map<String, ResearchAnswer> answers = new LinkedHashMap<>();
        for (Prepared p : prepared) {
            answers.put(p.golden().id(), p.done().orElseGet(() -> concluded(p,
                    answered.results().getOrDefault(p.id().toString(), new AnswererResult.Failed("no result")),
                    now)));
        }
        List<ClaimJudgeRequest> claims = prepared.stream()
                .flatMap(p -> judgeRequests(p, answers.get(p.golden().id())).stream()).toList();
        EvalBatch.Completed<Optional<Judgement>> judged = completed("judge", judge.judgeAll(claims));

        List<AnswerCaseResult> results = prepared.stream()
                .map(p -> result(p, answers.get(p.golden().id()), judged.results())).toList();
        AnswerEvalMetrics metrics = AnswerEvalMetrics.of(results);
        Optional<JudgeCalibration> calibration = reports.calibration();
        boolean judgeGated = calibration.map(c -> c.gates(judged.promptVersion())).orElse(false);
        AnswerEvalBaseline run = new AnswerEvalBaseline(RagGoldenFingerprint.of(cases),
                asOf.date() + "/" + version + "/" + model, judged.model(), judged.promptVersion(), answered.model(),
                answered.promptVersion(), assembly.searchMode().name(),
                metrics.answeredAnchorRetrieved().value().orElse(0), metrics.supported().value().orElse(0));
        AnswerEvalGate.Result gate = policy.gate(judgeGated).check(run, metrics, reports.baseline());

        AnswerEvalReport report = new AnswerEvalReport(run, metrics, results, answered.batchId(),
                answered.costUsd(), judged.batchId(), judged.costUsd(), calibration, judgeGated, clock.instant());
        reports.write(report, gate);
        log.info("Answer eval {}: {} cases, {} kept claims, {} USD; {}", gate.verdict(), results.size(),
                claims.size(), report.costUsd(), gate.failures().isEmpty() ? gate.message() : gate.failures());
        return new AnswerEvalResult(report, gate);
    }

    private Prepared prepare(RagGoldenCase c, Map<Anchor, AnchorResolver.Resolved> anchors, Instant now) {
        UUID id = UUID.randomUUID();
        Set<String> anchorChunks = new HashSet<>();
        AnchorResolver.groups(c, anchors).forEach(g -> g.forEach(chunk -> anchorChunks.add(chunk.toString())));
        Optional<Ticker> filter = c.tickers().size() == 1 ? c.tickers().stream().findFirst() : Optional.empty();
        SearchQuery query = AnswerAssembly.query(c.question(), filter);
        Optional<String> refusal = assembly.questionRefusal(query.text());
        if (refusal.isPresent()) {
            return new Prepared(c, id, anchorChunks, false, List.of(), ResearchSources.of(Optional.empty(),
                    List.of(), List.of()), Optional.of(AnswerAssembly.refused(id, query.text(),
                    filter.stream().toList(), refusal.get(), now)));
        }
        AnswerAssembly.Gathered gathered = assembly.gather(query);
        boolean retrieved = gathered.hits().stream().map(SearchHit::chunkId).map(UUID::toString)
                .anyMatch(anchorChunks::contains);
        Optional<ResearchAnswer> done = gathered.sources().isEmpty()
                ? Optional.of(AnswerAssembly.noAnswer(id, query.text(), gathered.tickers(), List.of(),
                gathered.sources(), false, Optional.empty(), now))
                : Optional.empty();
        return new Prepared(c, id, anchorChunks, retrieved, gathered.tickers(), gathered.sources(), done);
    }

    private ResearchAnswer concluded(Prepared p, AnswererResult result, Instant now) {
        return switch (result) {
            case AnswererResult.Drafted drafted -> assembly.conclude(p.id(), p.golden().question(), p.tickers(),
                    p.sources(), drafted, now, stage -> { });
            case AnswererResult.Failed(String reason) -> {
                log.info("Eval case {}: unusable answer ({}), counted as a fallback", p.golden().id(), reason);
                yield AnswerAssembly.noAnswer(p.id(), p.golden().question(), p.tickers(), List.of(), p.sources(),
                        true, Optional.empty(), now);
            }
            case AnswererResult.Deferred(String reason) -> throw new IllegalStateException(
                    "answer batch returned a deferred answer for " + p.golden().id() + ": " + reason);
        };
    }

    private static List<ClaimJudgeRequest> judgeRequests(Prepared p, ResearchAnswer answer) {
        List<ClaimJudgeRequest> requests = new ArrayList<>();
        for (int i = 0; i < answer.claims().size(); i++) {
            Claim claim = answer.claims().get(i);
            requests.add(new ClaimJudgeRequest(JudgedClaim.key(p.golden().id(), i), answer.id(), claim.text(),
                    claim.quote(), cited(p.sources(), claim)));
        }
        return requests;
    }

    private static List<ResearchSource> cited(ResearchSources sources, Claim claim) {
        return claim.sourceIds().stream().map(sources::byId).flatMap(Optional::stream).toList();
    }

    private static AnswerCaseResult result(Prepared p, ResearchAnswer answer,
                                           Map<String, Optional<Judgement>> judgements) {
        List<JudgedClaim> kept = new ArrayList<>();
        boolean anchorCited = false;
        for (int i = 0; i < answer.claims().size(); i++) {
            Claim claim = answer.claims().get(i);
            String key = JudgedClaim.key(p.golden().id(), i);
            List<ResearchSource> cited = cited(p.sources(), claim);
            anchorCited |= cited.stream().anyMatch(s -> p.anchorChunks().contains(s.sourceRef()));
            kept.add(new JudgedClaim(key, claim.text(), claim.sourceIds(), claim.quote(),
                    cited.stream().map(s -> s.id() + ": " + s.text().strip()).collect(Collectors.joining("\n")),
                    judgements.getOrDefault(key, Optional.empty())));
        }
        boolean refusedByCompliance = answer.status() == Status.REFUSED && answer.generation().isPresent();
        List<DroppedClaim.Reason> dropped = answer.dropped().stream().map(DroppedClaim::reason).toList();
        return new AnswerCaseResult(p.golden().id(), p.golden().kind(), p.golden().question(), p.anchorRetrieved(),
                answer.status(), refusedByCompliance, answer.fallback(), anchorCited, kept.size() + dropped.size(),
                kept, dropped);
    }

    private static <T> EvalBatch.Completed<T> completed(String what, EvalBatch<T> batch) {
        return switch (batch) {
            case EvalBatch.Completed<T> c -> c;
            case EvalBatch.Refused<T>(String reason) ->
                    throw new IllegalStateException("The " + what + " batch was refused: " + reason);
            case EvalBatch.Incomplete<T>(String batchId, String reason) ->
                    throw new IllegalStateException("The " + what + " batch " + batchId + " did not complete: "
                            + reason);
        };
    }
}
