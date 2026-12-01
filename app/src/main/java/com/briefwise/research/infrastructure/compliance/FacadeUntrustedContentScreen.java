package com.briefwise.research.infrastructure.compliance;

import com.briefwise.compliance.ComplianceFacade;
import com.briefwise.compliance.ComplianceFacade.ScreeningView;
import com.briefwise.research.domain.model.Screening;
import com.briefwise.research.domain.port.UntrustedContentScreen;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The ADR 0013 pattern list on filing text at ingest. A match publishes {@code InjectionSuspected} with the section
 * id; the section is stored and flagged, and retrieval leaves it out (slice 3). News items are screened again before
 * the research answer prompt (ADR 0038); a suspected item is left out of the sources.
 */
@Component
class FacadeUntrustedContentScreen implements UntrustedContentScreen {

    static final String SOURCE = "filing";
    static final String NEWS_SOURCE = "news";

    private final ComplianceFacade compliance;

    FacadeUntrustedContentScreen(ComplianceFacade compliance) {
        this.compliance = compliance;
    }

    @Override
    public Screening screen(UUID sectionId, String text) {
        ScreeningView result = compliance.screenUntrustedContent(sectionId, SOURCE, text);
        return new Screening(result.suspected(), result.matchedRules());
    }

    @Override
    public Screening screenNews(UUID newsId, String text) {
        ScreeningView result = compliance.screenUntrustedContent(newsId, NEWS_SOURCE, text);
        return new Screening(result.suspected(), result.matchedRules());
    }
}
