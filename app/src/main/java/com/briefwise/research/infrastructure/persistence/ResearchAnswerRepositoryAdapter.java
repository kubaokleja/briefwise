package com.briefwise.research.infrastructure.persistence;

import com.briefwise.research.domain.model.Claim;
import com.briefwise.research.domain.model.ClaimDraft;
import com.briefwise.research.domain.model.Confidence;
import com.briefwise.research.domain.model.DroppedClaim;
import com.briefwise.research.domain.model.ResearchAnswer;
import com.briefwise.research.domain.model.ResearchSource;
import com.briefwise.research.domain.port.ResearchAnswerRepository;
import com.briefwise.shared.domain.model.SourceType;
import com.briefwise.shared.domain.model.Ticker;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code research_answers} over plain JDBC (ADR 0038), like the news summaries: claims, dropped claims and sources are
 * JSONB documents, written and read whole. The stored JSON shape is the {@code Stored*} records here, independent of
 * the domain records, so a domain change does not silently change what old rows mean.
 */
@Component
@Transactional(readOnly = true)
class ResearchAnswerRepositoryAdapter implements ResearchAnswerRepository {

    record StoredClaim(String text, List<String> sourceIds, String quote) {}

    record StoredDropped(StoredClaim claim, String reason, String detail) {}

    /** {@code url} is null in answers stored before it existed. */
    record StoredSource(String id, String type, String sourceRef, String label, String text, Double similarity,
                        String url) {}

    private static final TypeReference<List<StoredClaim>> CLAIMS = new TypeReference<>() {};
    private static final TypeReference<List<StoredDropped>> DROPPED = new TypeReference<>() {};
    private static final TypeReference<List<StoredSource>> SOURCES = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    ResearchAnswerRepositoryAdapter(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    @Transactional
    public void save(ResearchAnswer a) {
        String claims = json.writeValueAsString(a.claims().stream().map(ResearchAnswerRepositoryAdapter::stored)
                .toList());
        String dropped = json.writeValueAsString(a.dropped().stream()
                .map(d -> new StoredDropped(stored(d.claim()), d.reason().name(), d.detail())).toList());
        String sources = json.writeValueAsString(a.sources().stream()
                .map(s -> new StoredSource(s.id(), s.type().name(), s.sourceRef(), s.label(), s.text(),
                        s.similarity().orElse(null), s.url().orElse(null)))
                .toList());
        try {
            jdbc.update(con -> {
                PreparedStatement ps = con.prepareStatement("""
                        INSERT INTO research_answers (id, question, tickers, status, claims, dropped_claims, sources,
                                                      confidence, refusal_rule, is_fallback, model, prompt_version,
                                                      generation_id, created_at)
                        VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?, ?, ?)""");
                ps.setObject(1, a.id());
                ps.setString(2, a.question());
                ps.setArray(3, con.createArrayOf("text", a.tickers().stream().map(Ticker::symbol).toArray()));
                ps.setString(4, a.status().name());
                ps.setString(5, claims);
                ps.setString(6, dropped);
                ps.setString(7, sources);
                ps.setString(8, a.confidence().map(Confidence::name).orElse(null));
                ps.setString(9, a.refusalRule().orElse(null));
                ps.setBoolean(10, a.fallback());
                ps.setString(11, a.generation().map(ResearchAnswer.Generation::model).orElse(null));
                ps.setString(12, a.generation().map(ResearchAnswer.Generation::promptVersion).orElse(null));
                ps.setObject(13, a.generation().flatMap(ResearchAnswer.Generation::generationId).orElse(null));
                ps.setTimestamp(14, Timestamp.from(a.createdAt()));
                return ps;
            });
        } catch (DuplicateKeyException e) {
            throw new IllegalStateException("Research answer " + a.id() + " is already stored", e);
        }
    }

    @Override
    public Optional<ResearchAnswer> findById(UUID id) {
        return jdbc.query("""
                SELECT id, question, tickers, status, claims::text AS claims, dropped_claims::text AS dropped_claims,
                       sources::text AS sources, confidence, refusal_rule, is_fallback, model, prompt_version,
                       generation_id, created_at
                FROM research_answers
                WHERE id = ?""", (rs, row) -> toAnswer(rs), id).stream().findFirst();
    }

    private ResearchAnswer toAnswer(ResultSet rs) throws SQLException {
        List<Ticker> tickers = Arrays.stream((String[]) rs.getArray("tickers").getArray()).map(Ticker::new).toList();
        List<Claim> claims = json.readValue(rs.getString("claims"), CLAIMS).stream()
                .map(c -> new Claim(c.text(), c.sourceIds(), c.quote())).toList();
        List<DroppedClaim> dropped = json.readValue(rs.getString("dropped_claims"), DROPPED).stream()
                .map(d -> new DroppedClaim(new ClaimDraft(d.claim().text(), d.claim().sourceIds(), d.claim().quote()),
                        DroppedClaim.Reason.valueOf(d.reason()), d.detail()))
                .toList();
        List<ResearchSource> sources = json.readValue(rs.getString("sources"), SOURCES).stream()
                .map(s -> new ResearchSource(s.id(), SourceType.valueOf(s.type()), s.sourceRef(), s.label(), s.text(),
                        Optional.ofNullable(s.similarity()), Optional.ofNullable(s.url())))
                .toList();
        String promptVersion = rs.getString("prompt_version");
        Optional<UUID> generationId = Optional.ofNullable(rs.getObject("generation_id", UUID.class));
        Optional<ResearchAnswer.Generation> generation = Optional.ofNullable(rs.getString("model"))
                .map(m -> new ResearchAnswer.Generation(m, promptVersion, generationId));
        return new ResearchAnswer(rs.getObject("id", UUID.class), rs.getString("question"), tickers,
                ResearchAnswer.Status.valueOf(rs.getString("status")), claims, dropped, sources,
                Optional.ofNullable(rs.getString("confidence")).map(Confidence::valueOf),
                Optional.ofNullable(rs.getString("refusal_rule")), rs.getBoolean("is_fallback"), generation,
                rs.getTimestamp("created_at").toInstant());
    }

    private static StoredClaim stored(Claim c) {
        return new StoredClaim(c.text(), c.sourceIds(), c.quote());
    }

    private static StoredClaim stored(ClaimDraft c) {
        return new StoredClaim(c.text(), c.sourceIds(), c.quote());
    }
}
