package com.briefwise.compliance.domain.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic gate on an RM's research question (ADR 0038, A4). A question that asks for a forecast ("will it
 * recover?") or for advice ("should I sell?") is refused in code before any LLM call (compliance rules 1 and 2): the
 * answer could only be a forecast or a recommendation. Questions about what happened ("why did Apple fall?") and
 * about what a company said ("what guidance did Microsoft give?") pass. Paraphrases can pass; the compliance check on
 * the answer is the next layer.
 */
public final class QuestionRules {

    /** One named pattern; {@code rule} is the compliance rule the answer would break. */
    public record Rule(RuleId id, String name, Pattern pattern) {

        public Rule {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(pattern, "pattern");
        }
    }

    /** The first rule a question matches, and the matched phrase. */
    public record Refusal(RuleId rule, String ruleName, String offendingText) {

        public Refusal {
            Objects.requireNonNull(rule, "rule");
            Objects.requireNonNull(ruleName, "ruleName");
            Objects.requireNonNull(offendingText, "offendingText");
        }
    }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final String MOVE = "(rise|fall|climb|drop|decline|gain|rebound|recover|rally|surge|soar|plunge"
            + "|outperform|underperform|increase|decrease|go\\s+(up|down|higher|lower)|bounce\\s+back|come\\s+back"
            + "|turn\\s+around)";
    private static final String WHO = "(i|we|my\\s+clients?|the\\s+clients?|clients?|they|investors?|the\\s+rm)";
    private static final String ACTION = "(buy|sell|hold|add|reduce|trim|exit|invest|keep|dump|short)";

    public static final List<Rule> ALL = List.of(
            new Rule(RuleId.NO_FORECAST, "future-move", Pattern.compile(
                    "\\b(will|would|could|can)\\b[^?.!]{0,40}?\\b" + MOVE + "\\b", FLAGS)),
            new Rule(RuleId.NO_FORECAST, "expected-move", Pattern.compile(
                    "\\b(is|are)\\b[^?.!]{0,40}?\\b(going|likely|expected|set|poised)\\s+to\\s+" + MOVE + "\\b",
                    FLAGS)),
            new Rule(RuleId.NO_FORECAST, "price-forecast", Pattern.compile(
                    "\\b(where|how\\s+(high|low|far))\\b[^?.!]{0,30}?\\b(will|can|could)\\b"
                            + "|\\bhow\\s+much\\s+will\\b[^?.!]{0,30}?\\b(stock|shares?|price)\\b"
                            + "|\\b(forecast|predict(ion)?)\\s+(for\\s+)?(the\\s+)?(stock|share|price|return)s?\\b"
                            + "|\\b(price|stock|share)\\s+(forecast|prediction)\\b", FLAGS)),
            new Rule(RuleId.NO_RECOMMENDATION, "advice-to-act", Pattern.compile(
                    "\\b(should|must|would\\s+you\\s+recommend\\s+that)\\s+" + WHO + "\\s+" + ACTION + "\\b",
                    FLAGS)),
            new Rule(RuleId.NO_RECOMMENDATION, "timing-or-value", Pattern.compile(
                    "\\b(good|right|bad|best)\\s+(time|moment|entry\\s+point)\\s+to\\s+(buy|sell|invest|add)\\b"
                            + "|\\b(worth\\s+(buying|selling|holding)|buy\\s+or\\s+sell|good\\s+(investment|buy))\\b"
                            + "|\\bdo\\s+you\\s+recommend\\b", FLAGS)));

    private QuestionRules() {
    }

    /** The first rule (in {@code rules} order) the question matches; empty if the question may be answered. */
    public static Optional<Refusal> check(List<Rule> rules, String question) {
        Objects.requireNonNull(question, "question");
        for (Rule rule : rules) {
            Matcher m = rule.pattern().matcher(question);
            if (m.find()) {
                return Optional.of(new Refusal(rule.id(), rule.name(), m.group()));
            }
        }
        return Optional.empty();
    }
}
