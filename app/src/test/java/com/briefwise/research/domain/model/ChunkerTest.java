package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.port.TokenCounter;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The token counter here counts words, so budgets can be checked by hand. The policy (40 / 8 / 6) and the header of
 * 4 "tokens" leave a body budget of 36.
 */
class ChunkerTest {

    private static final TokenCounter WORDS = text -> text.isBlank() ? 0 : text.strip().split("\\s+").length;
    private static final ChunkingPolicy POLICY = new ChunkingPolicy(40, 8, 6);
    private static final String HEADER = "AAPL 10-K Item 1A";
    private static final int BUDGET = 36;

    private final Chunker chunker = new Chunker(WORDS, POLICY);

    @Test
    void a_section_within_the_budget_is_one_chunk_with_its_stripped_text() {
        String text = "  First line of the section.\nSecond line.  \n";

        List<ChunkDraft> chunks = chunker.chunk(HEADER, text);

        assertThat(chunks).containsExactly(new ChunkDraft("First line of the section.\nSecond line.", 7));
    }

    @Test
    void long_sections_are_packed_by_whole_lines_within_the_budget() {
        // 12 lines of 10 words, each a single sentence
        String text = IntStream.range(0, 12).mapToObj(ChunkerTest::line).collect(Collectors.joining("\n"));

        List<ChunkDraft> chunks = chunker.chunk(HEADER, text);

        assertThat(chunks).hasSizeGreaterThan(3);
        assertThat(chunks).allSatisfy(c -> assertThat(c.tokens()).isLessThanOrEqualTo(BUDGET));
        // every chunk is made of whole lines: overlap (a whole 10-word line > 8) is empty, so lines are not repeated
        for (ChunkDraft chunk : chunks) {
            assertThat(chunk.text().split("\n")).allSatisfy(l -> assertThat(l).matches("Line \\d+ .* end\\."));
        }
        assertThat(chunks.stream().map(ChunkDraft::text).collect(Collectors.joining("\n"))).isEqualTo(text);
    }

    @Test
    void the_next_chunk_repeats_whole_trailing_sentences_up_to_the_overlap() {
        // one long paragraph of 4-word sentences: overlap = the last two sentences (8 words)
        String paragraph = IntStream.range(0, 20).mapToObj(i -> "Sentence " + i + " is short.")
                .collect(Collectors.joining(" "));

        List<ChunkDraft> chunks = chunker.chunk(HEADER, paragraph);

        assertThat(chunks).hasSizeGreaterThan(1);
        for (int i = 1; i < chunks.size(); i++) {
            List<String> previous = sentences(chunks.get(i - 1).text());
            List<String> next = sentences(chunks.get(i).text());
            assertThat(next.subList(0, 2)).isEqualTo(previous.subList(previous.size() - 2, previous.size()));
        }
        assertThat(chunks).allSatisfy(c -> assertThat(c.tokens()).isLessThanOrEqualTo(BUDGET + POLICY.minTailTokens()));
        assertThat(chunks).allSatisfy(c -> assertThat(c.text()).endsWith("short."));   // sentences are never cut
    }

    @Test
    void no_overlap_when_the_last_sentence_alone_is_longer_than_the_overlap() {
        String paragraph = IntStream.range(0, 8).mapToObj(i -> "Sentence " + i + " has exactly nine words in it here.")
                .collect(Collectors.joining(" "));

        List<ChunkDraft> chunks = chunker.chunk(HEADER, paragraph);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks.get(1).text()).startsWith("Sentence 4 ");   // chunk 1 held sentences 0-3 (36 words)
    }

    @Test
    void a_sentence_longer_than_the_budget_is_cut_into_words_with_an_overlap_of_words() {
        String sentence = IntStream.range(0, 100).mapToObj(i -> "w" + i).collect(Collectors.joining(" ")) + ".";

        List<ChunkDraft> chunks = chunker.chunk(HEADER, sentence);

        assertThat(chunks).allSatisfy(c -> assertThat(c.tokens()).isLessThanOrEqualTo(BUDGET + POLICY.minTailTokens()));
        assertThat(chunks.get(0).text()).startsWith("w0 w1 ");
        assertThat(chunks.get(0).tokens()).isEqualTo(BUDGET);
        assertThat(chunks.get(1).text()).startsWith("w28 ");   // the last 8 words of chunk 0 (w28..w35)
        assertThat(chunks.getLast().text()).endsWith("w99.");
    }

    @Test
    void a_table_row_is_never_split_and_the_header_row_is_not_repeated() {
        String header = "Segment | 2026 | 2025";
        String rows = IntStream.range(0, 10)
                .mapToObj(i -> "Segment " + i + " net sales | " + (100 + i) + " | " + (90 + i))
                .collect(Collectors.joining("\n"));
        String text = header + "\n" + rows;

        List<ChunkDraft> chunks = chunker.chunk(HEADER, text);

        assertThat(chunks).hasSizeGreaterThan(1);
        for (ChunkDraft chunk : chunks) {
            assertThat(chunk.text().split("\n"))
                    .allSatisfy(l -> assertThat(l).matches("Segment( \\d+ net sales)? \\| \\d+ \\| \\d+"));
        }
        assertThat(chunks.stream().filter(c -> c.text().contains(header)).count()).isEqualTo(1);
    }

    @Test
    void a_short_remainder_is_merged_into_the_previous_chunk() {
        // 3 lines of 12 words fill 36, then a 3-word tail below the minimum of 6
        String text = line12(0) + "\n" + line12(1) + "\n" + line12(2) + "\nShort tail here.";

        List<ChunkDraft> chunks = chunker.chunk(HEADER, text);

        assertThat(chunks).hasSize(1);
        assertThat(chunks.getFirst().tokens()).isEqualTo(39);
        assertThat(chunks.getFirst().text()).endsWith(line12(2) + "\nShort tail here.");
    }

    @Test
    void chunking_is_deterministic_and_versioned() {
        String text = IntStream.range(0, 30).mapToObj(ChunkerTest::line).collect(Collectors.joining("\n"));

        assertThat(chunker.chunk(HEADER, text)).isEqualTo(chunker.chunk(HEADER, text));
        assertThat(chunker.version()).isEqualTo("chunks-1/40-8-6");
    }

    @Test
    void a_header_that_leaves_no_room_fails_and_blank_text_is_rejected() {
        String longHeader = IntStream.range(0, 30).mapToObj(i -> "h" + i).collect(Collectors.joining(" "));

        assertThatThrownBy(() -> chunker.chunk(longHeader, "Some text."))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> chunker.chunk(HEADER, " \n "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void policy_rejects_impossible_parameters() {
        assertThatThrownBy(() -> new ChunkingPolicy(0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkingPolicy(100, 60, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChunkingPolicy(100, 10, 101)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Ten words, one sentence. */
    private static String line(int i) {
        return "Line " + i + " has a few words and then the end.";
    }

    /** Twelve words, one sentence. */
    private static String line12(int i) {
        return "Line " + i + " has twelve words in it and then it is done.";
    }

    private static List<String> sentences(String text) {
        return List.of(text.split("(?<=\\.) "));
    }
}
