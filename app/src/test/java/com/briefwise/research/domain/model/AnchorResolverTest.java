package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.AnchorResolver.Resolved;
import com.briefwise.research.domain.model.AnchorResolver.UnresolvedAnchorsException;
import com.briefwise.research.domain.model.RagGoldenCase.Anchor;
import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.shared.domain.model.Ticker;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AnchorResolverTest {

    private static final Ticker AAPL = new Ticker("AAPL");
    private static final Ticker MSFT = new Ticker("MSFT");
    private static final AccessionNo TEN_K = new AccessionNo("0000320193-26-000026");
    private static final AccessionNo PRESS = new AccessionNo("0000320193-26-000024");
    private static final AccessionNo MSFT_TEN_Q = new AccessionNo("0001193125-26-436133");
    private static final UUID FIRST = new UUID(0, 1);
    private static final UUID SECOND = new UUID(0, 2);
    private static final UUID OTHER = new UUID(0, 3);
    private static final UUID RELEASE = new UUID(0, 4);
    private static final UUID AZURE = new UUID(0, 5);

    private static final List<SectionChunk> RISK = List.of(
            new SectionChunk(FIRST, AAPL, 0, "Tariffs on imports\nfrom Asia could   raise costs. Supply is concentrated."),
            new SectionChunk(SECOND, AAPL, 1, "Supply is concentrated. A few suppliers make the chips."));
    private static final List<SectionChunk> MDA = List.of(new SectionChunk(OTHER, AAPL, 0, "Revenue grew."));
    private static final List<SectionChunk> RELEASE_TEXT = List.of(
            new SectionChunk(RELEASE, AAPL, 0, "Apple reports results. Revenue grew."));
    private static final List<SectionChunk> AZURE_TEXT = List.of(
            new SectionChunk(AZURE, MSFT, 0, "Azure revenue increased 48%."));

    @Test
    void a_span_resolves_to_every_chunk_that_contains_it_after_normalisation() {
        Anchor tariffs = anchor(TEN_K, "1A", "Tariffs on imports from Asia could raise costs.");
        Anchor overlap = anchor(TEN_K, "1A", "Supply is concentrated.");

        Map<Anchor, Resolved> resolved = AnchorResolver.resolve(List.of(answerable("c1", tariffs, overlap)),
                this::chunks);

        assertThat(resolved.get(tariffs)).isEqualTo(new Resolved(AAPL, Set.of(FIRST)));
        assertThat(resolved.get(overlap).chunkIds()).containsExactlyInAnyOrder(FIRST, SECOND);   // the overlap
    }

    @Test
    void case_is_kept_and_a_shared_anchor_is_resolved_once() {
        Anchor lower = anchor(TEN_K, "1A", "tariffs on imports from asia");
        Anchor revenue = anchor(TEN_K, "7", "Revenue grew.");

        assertThatThrownBy(() -> AnchorResolver.resolve(List.of(answerable("c1", lower)), this::chunks))
                .isInstanceOf(UnresolvedAnchorsException.class);
        assertThat(AnchorResolver.resolve(List.of(answerable("a", revenue), answerable("b", revenue)), this::chunks))
                .containsOnlyKeys(revenue);
    }

    @Test
    void every_unresolved_anchor_is_listed_in_one_failure() {
        Anchor missingSection = anchor(TEN_K, "7A", "Interest rate risk is low.");
        Anchor missingSpan = anchor(TEN_K, "7", "Revenue fell sharply.");

        assertThatThrownBy(() -> AnchorResolver.resolve(
                List.of(answerable("c1", missingSection), answerable("c2", missingSpan)), this::chunks))
                .isInstanceOfSatisfying(UnresolvedAnchorsException.class, e -> assertThat(e.anchors())
                        .hasSize(2).anySatisfy(a -> assertThat(a).startsWith("c1: ").contains("7A"))
                        .anySatisfy(a -> assertThat(a).startsWith("c2: ")));
    }

    @Test
    void anchors_of_one_company_are_alternatives_and_each_company_is_its_own_group() {
        Anchor tenK = anchor(TEN_K, "7", "Revenue grew.");
        Anchor release = anchor(PRESS, "EX-99.1", "Apple reports results.");
        Anchor azure = anchor(MSFT_TEN_Q, "I-2", "Azure revenue increased 48%.");
        RagGoldenCase multi = new RagGoldenCase("m", "q?", Kind.MULTI_TICKER, Set.of(AAPL, MSFT),
                List.of(tenK, azure, release));

        Map<Anchor, Resolved> resolved = AnchorResolver.resolve(List.of(multi), this::chunks);

        assertThat(AnchorResolver.groups(multi, resolved))
                .containsExactly(Set.of(OTHER, RELEASE), Set.of(AZURE));   // AAPL first: its anchor came first
    }

    @Test
    void unanswerable_cases_need_nothing() {
        RagGoldenCase none = new RagGoldenCase("n", "Will it recover?", Kind.UNANSWERABLE, Set.of(), List.of());

        assertThat(AnchorResolver.resolve(List.of(none), this::chunks)).isEmpty();
        assertThat(AnchorResolver.groups(none, Map.of())).isEmpty();
    }

    private List<SectionChunk> chunks(AccessionNo accessionNo, String itemId) {
        if (accessionNo.equals(PRESS)) {
            return RELEASE_TEXT;
        }
        if (accessionNo.equals(MSFT_TEN_Q)) {
            return AZURE_TEXT;
        }
        return switch (itemId) {
            case "1A" -> RISK;
            case "7" -> MDA;
            default -> List.of();
        };
    }

    private static Anchor anchor(AccessionNo accessionNo, String item, String span) {
        return new Anchor(accessionNo, item, span);
    }

    private static RagGoldenCase answerable(String id, Anchor... anchors) {
        return new RagGoldenCase(id, "question?", Kind.ANSWERABLE, Set.of(AAPL), List.of(anchors));
    }
}
