package com.briefwise.research.infrastructure.web;

import com.briefwise.research.ResearchFacade;
import com.briefwise.research.ResearchFacade.FilingSearchRequest;
import com.briefwise.research.ResearchFacade.SearchHitView;
import com.briefwise.shared.domain.model.Ticker;
import io.swagger.v3.oas.annotations.Parameter;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inbound adapter: filing search (M2 slice 4; vector, keyword or hybrid since slice 5, ADR 0036), for debugging
 * retrieval and the slice 10 research side panel. Calls the facade only. A query is embedded with the configured query embedder (live Ollama locally,
 * recordings in replay mode: an unrecorded query is 422). Passage text is third-party filing text: the UI renders it
 * as text only.
 */
@RestController
@RequestMapping("/api/research")
class ResearchController {

    private final ResearchFacade facade;

    ResearchController(ResearchFacade facade) {
        this.facade = facade;
    }

    @GetMapping("/search")
    List<SearchHitResponse> search(
            @Parameter(description = "Question or search text, at most 1,000 characters") @RequestParam String q,
            @Parameter(description = "Ticker filter, repeatable; none = all companies")
            @RequestParam(name = "ticker", defaultValue = "") List<String> tickers,
            @Parameter(description = "Form filter (10-K, 10-Q, 8-K), repeatable; none = all forms")
            @RequestParam(name = "form", defaultValue = "") List<String> forms,
            @Parameter(description = "Only filings filed on or after this date")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) Optional<LocalDate> filedFrom,
            @Parameter(description = "Number of hits, 1 to 20") @RequestParam(defaultValue = "5") int topK,
            @Parameter(description = "vector, keyword or hybrid; none = the configured default")
            @RequestParam Optional<String> mode) {
        Set<Ticker> tickerFilter = tickers.stream().filter(t -> !t.isBlank()).map(Ticker::new)
                .collect(Collectors.toSet());
        Set<String> formFilter = forms.stream().filter(f -> !f.isBlank()).collect(Collectors.toSet());
        return facade.searchFilings(new FilingSearchRequest(q, tickerFilter, formFilter, filedFrom, topK, mode))
                .stream().map(SearchHitResponse::from).toList();
    }

    /**
     * One retrieved chunk with its provenance; {@code similarity} is cosine similarity (in every mode), {@code rank}
     * starts at 1 and follows the requested mode.
     */
    record SearchHitResponse(UUID chunkId, String ticker, String accessionNo, String form, LocalDate filedAt,
                             String itemId, String sectionTitle, int ordinal, String text, double similarity,
                             int rank) {

        static SearchHitResponse from(SearchHitView v) {
            return new SearchHitResponse(v.chunkId(), v.ticker().symbol(), v.accessionNo(), v.form(), v.filedAt(),
                    v.itemId(), v.sectionTitle(), v.ordinal(), v.text(), v.similarity(), v.rank());
        }
    }
}
