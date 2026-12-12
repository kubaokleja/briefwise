package com.briefwise.jobs.infrastructure.research;

import com.briefwise.jobs.domain.model.EvalResult;
import com.briefwise.jobs.domain.port.FilingPipeline;
import com.briefwise.research.ResearchFacade;
import com.briefwise.research.ResearchFacade.AnswerEvalView;
import com.briefwise.research.ResearchFacade.FailedFilingView;
import com.briefwise.research.ResearchFacade.FilingIngestSummaryView;
import com.briefwise.research.ResearchFacade.QueryRecordingView;
import com.briefwise.research.ResearchFacade.RetrievalEvalView;
import com.briefwise.shared.domain.model.Ticker;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import org.springframework.stereotype.Component;

@Component
class FacadeFilingPipeline implements FilingPipeline {

    private final ResearchFacade research;

    FacadeFilingPipeline(ResearchFacade research) {
        this.research = research;
    }

    @Override
    public Map<String, Object> ingestHeld() {
        FilingIngestSummaryView s = research.ingestHeld();
        long failedListings = s.failed().stream().filter(f -> f.accessionNo().isEmpty()).count();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("companies", s.companies().size());
        result.put("skippedTickers", s.skipped().stream().map(Ticker::symbol).toList());
        result.put("selected", s.selected());
        result.put("inserted", s.inserted());
        result.put("replaced", s.replaced());
        result.put("unchanged", s.unchanged());
        result.put("sections", s.sections());
        result.put("suspectedSections", s.suspectedSections());
        result.put("chunks", s.chunks());
        result.put("rechunkedFilings", s.rechunkedFilings());
        result.put("embeddedTokens", s.embeddedTokens());
        result.put("embeddingBatches", s.embeddingBatches());
        result.put("embeddingMillis", s.embeddingLatency().toMillis());
        result.put("attempted", s.selected() + (int) failedListings);
        result.put("failed", s.failed().size());
        result.put("failedFilings", failures(s.failed()));
        return result;
    }

    @Override
    public Map<String, Object> recordQueryEmbeddings() {
        QueryRecordingView r = research.recordQueryEmbeddings();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("model", r.model());
        result.put("questions", r.questions());
        result.put("embedded", r.embedded());
        result.put("kept", r.kept());
        result.put("dropped", r.dropped());
        return result;
    }

    @Override
    public EvalResult evaluateRetrieval() {
        RetrievalEvalView r = research.evaluateRetrieval();
        Map<String, Object> figures = new LinkedHashMap<>();
        figures.put("verdict", r.verdict());
        figures.put("model", r.model());
        figures.put("chunkerVersion", r.chunkerVersion());
        figures.put("queryProvider", r.queryProvider());
        figures.put("method", r.method());
        figures.put("cases", r.cases());
        figures.put("filteredRecallAt5", r.filteredRecallAt5());
        figures.put("unfilteredRecallAt5", r.unfilteredRecallAt5());
        figures.put("filteredMrrAt10", r.filteredMrrAt10());
        figures.put("filteredNdcgAt10", r.filteredNdcgAt10());
        figures.put("filteredAnnRecallAt5", r.filteredAnnRecallAt5());
        figures.put("filteredMisses", r.filteredMisses());
        return new EvalResult(r.passed(), r.message(), figures);
    }

    @Override
    public EvalResult evaluateAnswers() {
        AnswerEvalView r = research.evaluateAnswers();
        Map<String, Object> figures = new LinkedHashMap<>();
        figures.put("verdict", r.verdict());
        figures.put("answerModel", r.answerModel());
        figures.put("judgeModel", r.judgeModel());
        figures.put("judgeGated", r.judgeGated());
        figures.put("cases", r.cases());
        figures.put("dontKnowAccuracy", rate(r.dontKnowAccuracy()));
        figures.put("answeredAnchorRetrieved", rate(r.answeredAnchorRetrieved()));
        figures.put("supported", rate(r.supported()));
        figures.put("unsupported", rate(r.unsupported()));
        figures.put("costUsd", r.costUsd());
        return new EvalResult(r.passed(), r.message(), figures);
    }

    /** A measured rate, or {@code "n/a"} when there was nothing to measure. */
    private static Object rate(OptionalDouble value) {
        return value.isPresent() ? (Object) value.getAsDouble() : "n/a";
    }

    /** {@code TICKER accession: reason}, or {@code TICKER listing: reason} when the listing itself failed. */
    private static List<String> failures(List<FailedFilingView> failed) {
        return failed.stream()
                .map(f -> f.ticker().symbol() + " " + f.accessionNo().orElse("listing") + ": " + f.reason())
                .toList();
    }
}
