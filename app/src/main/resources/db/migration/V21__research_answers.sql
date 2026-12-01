-- Context: research. Every research question and what the RM got back (M2 slice 7, ADR 0038), kept for audit and
-- reload. Claims, dropped claims and sources are JSONB documents written and read whole, never queried inside.
-- generation_id has no FK: contexts reference each other by id through facades (ai_generation_log is aiops').
CREATE TABLE research_answers (
    id             UUID PRIMARY KEY,                -- assigned in code before the LLM call (the generation's subject)
    question       TEXT NOT NULL,
    tickers        TEXT[] NOT NULL,                 -- the companies asked about, upper case
    status         VARCHAR(16) NOT NULL CHECK (status IN ('ANSWERED', 'NO_ANSWER', 'REFUSED')),
    claims         JSONB NOT NULL DEFAULT '[]',     -- kept claims: [{text, sourceIds, quote}]
    dropped_claims JSONB NOT NULL DEFAULT '[]',     -- [{claim: {text, sourceIds, quote}, reason, detail}]
    sources        JSONB NOT NULL DEFAULT '[]',     -- what the model saw: [{id, type, sourceRef, label, text, similarity}]
    confidence     VARCHAR(8) CHECK (confidence IN ('LOW', 'MEDIUM', 'HIGH')),
    refusal_rule   VARCHAR(32),                     -- NO_FORECAST, NO_RECOMMENDATION, ... for REFUSED
    is_fallback    BOOLEAN NOT NULL,                -- no structurally valid model output after the re-ask
    model          VARCHAR(100),                    -- NULL when no model answered (refused before the call, no sources)
    prompt_version VARCHAR(32),
    generation_id  UUID,                            -- the ai_generation_log row; NULL for a replayed answer
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- the domain invariants of ResearchAnswer, so a row written by any code path means the same
    CHECK ((status = 'ANSWERED') = (confidence IS NOT NULL)),
    CHECK ((status = 'ANSWERED') = (claims <> '[]'::jsonb)),
    CHECK ((status = 'REFUSED') = (refusal_rule IS NOT NULL)),
    CHECK (NOT is_fallback OR status = 'NO_ANSWER'),
    CHECK ((model IS NULL) = (prompt_version IS NULL)),
    CHECK (generation_id IS NULL OR model IS NOT NULL)
);
-- No secondary index: the only read is by id (GET /api/research/answers/{id}). A history list would add one.
