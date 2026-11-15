package com.briefwise.research.application;

import com.briefwise.research.domain.model.ChunkDraft;
import com.briefwise.research.domain.model.ChunkHeader;
import com.briefwise.research.domain.model.ChunkInput;
import com.briefwise.research.domain.model.Chunker;
import com.briefwise.research.domain.model.ChunkingOutcome;
import com.briefwise.research.domain.model.EmbeddedDocument;
import com.briefwise.research.domain.model.Filing;
import com.briefwise.research.domain.model.FilingChunk;
import com.briefwise.research.domain.model.ScreenedSection;
import com.briefwise.research.domain.port.ChunkRepository;
import com.briefwise.research.domain.port.DocumentEmbedder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Chunks and embeds one stored filing (ADR 0027 to 0030). Sections flagged by the injection screen are skipped, so
 * retrieval can never return their text (ADR 0013). The chunks of a filing are always rebuilt as a whole: when the
 * filing is new or replaced, or when its stored chunks are missing or come from another chunker version or embedding
 * model. A rebuild that fails (model down) leaves the old chunks, and the next run tries again.
 */
@Service
class FilingChunkService {

    private static final Logger log = LoggerFactory.getLogger(FilingChunkService.class);

    private final Chunker chunker;
    private final DocumentEmbedder embedder;
    private final ChunkRepository chunks;

    FilingChunkService(Chunker chunker, DocumentEmbedder embedder, ChunkRepository chunks) {
        this.chunker = chunker;
        this.embedder = embedder;
        this.chunks = chunks;
    }

    /** For a filing whose content is unchanged: keeps current chunks, rebuilds stale or missing ones. */
    ChunkingOutcome ensureCurrent(Filing filing) {
        ChunkRepository.ChunkCount count = chunks.count(filing.id(), chunker.version(), embedder.model());
        if (count.upToDate()) {
            return ChunkingOutcome.kept(count.all());
        }
        return rebuild(filing);
    }

    /** {@code filing.id()} must be the stored id. */
    ChunkingOutcome rebuild(Filing filing) {
        List<ChunkInput> inputs = new ArrayList<>();
        List<UUID> sectionIds = new ArrayList<>();
        List<ChunkDraft> drafts = new ArrayList<>();
        for (ScreenedSection section : filing.sections()) {
            if (section.screening().suspected()) {
                continue;
            }
            String header = ChunkHeader.of(filing.ticker(), filing.ref().type(), filing.ref().filedAt(),
                    section.section().itemId(), section.section().title());
            List<ChunkDraft> sectionChunks = chunker.chunk(header, section.section().text());
            for (int ordinal = 0; ordinal < sectionChunks.size(); ordinal++) {
                ChunkDraft draft = sectionChunks.get(ordinal);
                inputs.add(new ChunkInput(section.section().itemId(), ordinal, header, draft.text()));
                sectionIds.add(section.id());
                drafts.add(draft);
            }
        }
        EmbeddedDocument embedded = inputs.isEmpty()
                ? new EmbeddedDocument(List.of(), 0, 0, Duration.ZERO)
                : embedder.embed(filing.ref().accessionNo(), inputs);
        if (embedded.vectors().size() != inputs.size()) {
            throw new IllegalStateException("Embedder returned " + embedded.vectors().size() + " vectors for "
                    + inputs.size() + " chunks of " + filing.ref().accessionNo());
        }
        List<FilingChunk> rows = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            rows.add(new FilingChunk(UUID.randomUUID(), sectionIds.get(i), inputs.get(i).ordinal(),
                    drafts.get(i).text(), drafts.get(i).tokens(), embedded.vectors().get(i)));
        }
        chunks.replace(filing, chunker.version(), embedder.model(), rows);
        log.info("Filing {} {}: {} chunks ({}, {}), {} model tokens in {} batches, {} ms", filing.ticker().symbol(),
                filing.ref().accessionNo(), rows.size(), chunker.version(), embedder.model(), embedded.tokens(),
                embedded.batches(), embedded.latency().toMillis());
        return new ChunkingOutcome(rows.size(), !rows.isEmpty(), embedded.tokens(), embedded.batches(),
                embedded.latency());
    }
}
