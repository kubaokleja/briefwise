package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.Screening;
import java.util.UUID;

/**
 * Outbound port: injection screening of third-party text (ADR 0013): filing sections at ingest, news items before
 * they go into the research answer prompt (ADR 0038).
 */
public interface UntrustedContentScreen {

    Screening screen(UUID sectionId, String text);

    Screening screenNews(UUID newsId, String text);
}
