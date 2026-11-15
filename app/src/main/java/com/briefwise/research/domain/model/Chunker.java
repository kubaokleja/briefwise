package com.briefwise.research.domain.model;

import com.briefwise.research.domain.port.TokenCounter;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Cuts the text of one section into chunks for embedding (ADR 0027). Pure and deterministic: the same text, header
 * and policy always give the same chunks, which the vector snapshot relies on (ADR 0029).
 *
 * <p>Section-bounded recursive split. A section that fits the budget is one chunk. A longer one is cut into pieces,
 * as coarse as fit the budget: a whole line (a paragraph or a table row), else the sentences of the line
 * ({@link BreakIterator}), else the words of a sentence (the hard cut). Pieces are then packed greedily up to the
 * budget, so a chunk ends at a line end whenever one is close enough. A table row is never split into sentences; only
 * a row longer than the whole budget is cut, into words. The table header row is not repeated.
 *
 * <p>Each chunk after the first starts with the trailing sentences of the previous one, up to the overlap budget
 * (none if the last sentence alone is longer), so a fact cut at a chunk border is still whole in one of them. After a
 * hard cut the overlap is words, about the same number of tokens. A remainder below {@code minTailTokens} is merged
 * into the previous chunk, which may then exceed the budget by that much.
 *
 * <p>Token counts come from the {@link TokenCounter}; the budget is {@code maxTokens} minus the header and the line
 * break that joins it to the chunk.
 */
public final class Chunker {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    /** Tables are extracted as {@code cell | cell} rows (HtmlText). */
    private static final String TABLE_CELL_SEPARATOR = " | ";
    private static final String LINE = "\n";
    private static final String SPACE = " ";

    private final TokenCounter tokens;
    private final ChunkingPolicy policy;

    public Chunker(TokenCounter tokens, ChunkingPolicy policy) {
        this.tokens = Objects.requireNonNull(tokens, "tokens");
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    public String version() {
        return policy.version();
    }

    /**
     * @param header the {@link ChunkHeader} the chunks are embedded with; only its length counts here
     * @param text   the section text, lines separated by {@code \n}
     * @throws IllegalArgumentException if the text is blank
     * @throws IllegalStateException    if the header leaves no room for the overlap and a remainder
     */
    public List<ChunkDraft> chunk(String header, String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("text must not be blank");
        }
        int budget = policy.maxTokens() - tokens.count(header + LINE);
        if (budget <= policy.overlapTokens() + policy.minTailTokens()) {
            throw new IllegalStateException("Header of " + tokens.count(header) + " tokens leaves " + budget
                    + " for the chunk text, too few for policy " + policy.version() + ": " + header);
        }
        String body = text.strip();
        int whole = tokens.count(body);
        if (whole <= budget) {
            return List.of(new ChunkDraft(body, whole));
        }
        return pack(pieces(body, budget), budget);
    }

    // --- cutting -------------------------------------------------------------------------------------------------

    private List<Piece> pieces(String body, int budget) {
        List<Piece> pieces = new ArrayList<>();
        for (String raw : body.split(LINE)) {
            String line = raw.strip();
            if (line.isEmpty()) {
                continue;
            }
            if (tokens.count(line) <= budget) {
                pieces.add(new Piece(line, LINE, isTableRow(line) ? Kind.ROW : Kind.LINE));
            } else if (isTableRow(line)) {
                words(line, LINE, pieces);
            } else {
                String separator = LINE;
                for (String sentence : sentences(line)) {
                    if (tokens.count(sentence) <= budget) {
                        pieces.add(new Piece(sentence, separator, Kind.SENTENCE));
                    } else {
                        words(sentence, separator, pieces);
                    }
                    separator = SPACE;
                }
            }
        }
        return pieces;
    }

    private static void words(String text, String firstSeparator, List<Piece> into) {
        String separator = firstSeparator;
        for (String word : WHITESPACE.split(text.strip())) {
            if (!word.isEmpty()) {
                into.add(new Piece(word, separator, Kind.WORD));
                separator = SPACE;
            }
        }
    }

    private static List<String> sentences(String line) {
        BreakIterator it = BreakIterator.getSentenceInstance(Locale.US);
        it.setText(line);
        List<String> sentences = new ArrayList<>();
        int start = it.first();
        for (int end = it.next(); end != BreakIterator.DONE; start = end, end = it.next()) {
            String sentence = line.substring(start, end).strip();
            if (!sentence.isEmpty()) {
                sentences.add(sentence);
            }
        }
        return sentences;
    }

    private static boolean isTableRow(String line) {
        return line.contains(TABLE_CELL_SEPARATOR);
    }

    // --- packing -------------------------------------------------------------------------------------------------

    private List<ChunkDraft> pack(List<Piece> pieces, int budget) {
        List<Draft> drafts = new ArrayList<>();
        Draft current = new Draft(List.of());
        for (Piece piece : pieces) {
            if (current.fresh.isEmpty() || fits(current.with(piece), budget)) {
                current.fresh.add(piece);
                continue;
            }
            drafts.add(current);
            List<Piece> overlap = overlap(current.all());
            current = new Draft(overlap);
            if (!overlap.isEmpty() && !fits(current.with(piece), budget)) {
                current = new Draft(List.of());
            }
            current.fresh.add(piece);
        }
        drafts.add(current);
        mergeShortTail(drafts);
        return drafts.stream().map(d -> {
            String text = join(d.all());
            return new ChunkDraft(text, tokens.count(text));
        }).toList();
    }

    /** Whole trailing units of the chunk, up to the overlap budget; a long last line gives its last sentences. */
    private List<Piece> overlap(List<Piece> chunk) {
        List<Piece> tail = new ArrayList<>();
        int used = 0;
        for (int i = chunk.size() - 1; i >= 0; i--) {
            Piece piece = chunk.get(i);
            List<Piece> units = piece.kind == Kind.LINE && tokens.count(piece.text) > policy.overlapTokens()
                    ? sentencePieces(piece)
                    : List.of(piece);
            for (int u = units.size() - 1; u >= 0; u--) {
                int cost = tokens.count(units.get(u).text);
                if (used + cost > policy.overlapTokens()) {
                    return tail.reversed();
                }
                tail.add(units.get(u));
                used += cost;
            }
        }
        return tail.reversed();
    }

    private static List<Piece> sentencePieces(Piece line) {
        List<Piece> units = new ArrayList<>();
        String separator = line.separator;
        for (String sentence : sentences(line.text)) {
            units.add(new Piece(sentence, separator, Kind.SENTENCE));
            separator = SPACE;
        }
        return units;
    }

    /** A remainder below the minimum joins the previous chunk (its new text only, not the overlap again). */
    private void mergeShortTail(List<Draft> drafts) {
        if (drafts.size() < 2) {
            return;
        }
        Draft last = drafts.getLast();
        if (tokens.count(join(last.fresh)) >= policy.minTailTokens()) {
            return;
        }
        drafts.removeLast();
        drafts.getLast().fresh.addAll(last.fresh);
    }

    private boolean fits(List<Piece> pieces, int budget) {
        return tokens.count(join(pieces)) <= budget;
    }

    private static String join(List<Piece> pieces) {
        StringBuilder text = new StringBuilder();
        for (Piece piece : pieces) {
            if (!text.isEmpty()) {
                text.append(piece.separator);
            }
            text.append(piece.text);
        }
        return text.toString();
    }

    private enum Kind { LINE, ROW, SENTENCE, WORD }

    /** A unit of text and the separator that joins it to the unit before it. */
    private record Piece(String text, String separator, Kind kind) {}

    /** One chunk being built: the overlap copied from the previous chunk, then its own new pieces. */
    private static final class Draft {

        private final List<Piece> overlap;
        private final List<Piece> fresh = new ArrayList<>();

        Draft(List<Piece> overlap) {
            this.overlap = List.copyOf(overlap);
        }

        List<Piece> all() {
            List<Piece> all = new ArrayList<>(overlap);
            all.addAll(fresh);
            return all;
        }

        List<Piece> with(Piece next) {
            List<Piece> all = all();
            all.add(next);
            return all;
        }
    }
}
