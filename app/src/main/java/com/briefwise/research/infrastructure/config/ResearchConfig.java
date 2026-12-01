package com.briefwise.research.infrastructure.config;

import com.briefwise.research.domain.model.AnswerPolicy;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.model.CompanyAliases;
import com.briefwise.research.domain.model.ChunkingPolicy;
import com.briefwise.research.domain.model.ConfidencePolicy;
import com.briefwise.research.domain.model.FilingSelectionPolicy;
import com.briefwise.research.domain.model.QueryRewriter;
import com.briefwise.research.domain.model.SearchPolicy;
import com.briefwise.research.domain.port.TokenCounter;
import com.briefwise.shared.domain.model.Ticker;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Turns {@code briefwise.research.*} into the domain policies of the research services. */
@Configuration(proxyBeanMethods = false)
class ResearchConfig {

    @Bean
    FilingSelectionPolicy filingSelectionPolicy(ResearchProperties properties) {
        return new FilingSelectionPolicy(properties.ingest().lookbackDays(), properties.ingest().asOf());
    }

    @Bean
    Chunker chunker(ResearchProperties properties, TokenCounter tokens) {
        ResearchProperties.Chunking c = properties.chunking();
        return new Chunker(tokens, new ChunkingPolicy(c.maxTokens(), c.overlapTokens(), c.minTailTokens()));
    }

    @Bean
    SearchPolicy searchPolicy(ResearchProperties properties) {
        ResearchProperties.Search s = properties.search();
        return new SearchPolicy(s.mode(), s.candidates(), s.rrfK(), properties.rewrite().enabled());
    }

    @Bean
    AnswerPolicy answerPolicy(ResearchProperties properties) {
        ResearchProperties.Answer a = properties.answer();
        return new AnswerPolicy(a.newsWindow(),
                new ConfidencePolicy(a.confidence().highSimilarity(), a.confidence().lowSimilarity()));
    }

    @Bean
    QueryRewriter queryRewriter(ResearchProperties properties) {
        Map<Ticker, List<String>> aliases = new LinkedHashMap<>();
        properties.rewrite().aliases().forEach((symbol, names) -> aliases.put(new Ticker(symbol), names));
        return new QueryRewriter(new CompanyAliases(aliases));
    }
}
