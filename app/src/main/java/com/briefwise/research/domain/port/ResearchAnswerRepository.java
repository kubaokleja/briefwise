package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.ResearchAnswer;
import java.util.Optional;
import java.util.UUID;

/** Outbound port: stored research answers (ADR 0038), for audit and reload. Answers are written once. */
public interface ResearchAnswerRepository {

    /** @throws IllegalStateException if an answer with this id is already stored */
    void save(ResearchAnswer answer);

    Optional<ResearchAnswer> findById(UUID id);
}
