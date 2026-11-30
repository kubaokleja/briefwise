package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.PeriodWindow.Kind;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps the period phrases of a question to one filing-date window (ADR 0037), deterministically: no model.
 * <ul>
 *   <li>A completed quarter or fiscal year ("Q3", "third quarter", "the December quarter", "last quarter", "last
 *       fiscal year", "fiscal 2026") is a {@link Kind#REPORTED} window: the day after it ends to
 *       {@value #REPORTING_DAYS} days later (earnings 8-K, 10-Q within 40 days, 10-K within 60).</li>
 *   <li>A month, a season or the current period ("in November", "this summer", "last spring", "this quarter",
 *       "this year", "this fiscal year") is an {@link Kind#EVENT} window: its first day to {@value #EVENT_DAYS} days
 *       after its end (8-K within 4 business days).</li>
 * </ul>
 * Both are capped at {@code asOf}. Without a year the latest occurrence is taken: the latest completed one for a
 * reported period and after "last", else the latest that has begun. Fiscal phrases (quarters by number, last / this
 * quarter, fiscal years) need the company's {@link FiscalCalendar}; calendar-named ones (months, seasons, "the
 * December quarter", "this year") do not. Seasons are meteorological (spring March to May, ...; winter 2026 is
 * December 2025 to February 2026).
 * <p>
 * Nothing is rewritten when no phrase matches, when a matched phrase cannot be resolved (a fiscal phrase without a
 * calendar, a period that has not happened or ended yet) or when the phrases give different windows. Vague words
 * ("recent", "lately"), a bare year and future words ("next month") are not phrases at all. A matched phrase is
 * masked, so "the December quarter" is not also read as "December".
 */
public final class PeriodResolver {

    static final int REPORTING_DAYS = 75;
    static final int EVENT_DAYS = 7;

    private static final String MONTHS =
            "january|february|march|april|may|june|july|august|september|sept|october|november|december";
    private static final Map<String, Integer> ORDINALS = Map.of("first", 1, "second", 2, "third", 3, "fourth", 4,
            "1st", 1, "2nd", 2, "3rd", 3, "4th", 4);
    private static final Map<String, Integer> SEASON_START = Map.of("spring", 3, "summer", 6, "autumn", 9,
            "fall", 9, "winter", 12);

    private record Context(LocalDate asOf, Optional<FiscalCalendar> fiscal) {
    }

    /** {@code resolve} returns empty when the phrase matched but cannot be resolved. */
    private record Rule(Pattern pattern, BiFunction<MatchResult, Context, Optional<PeriodWindow>> resolve) {

        static Rule of(String regex, BiFunction<MatchResult, Context, Optional<PeriodWindow>> resolve) {
            return new Rule(Pattern.compile(regex), resolve);
        }
    }

    private static final List<Rule> RULES = List.of(
            // Q3, 3Q, third quarter, fiscal Q3 2026, third quarter of fiscal 2026
            Rule.of("\\b(?:fiscal\\s+|fy\\s*)?(?:q([1-4])|([1-4])q|(first|second|third|fourth|1st|2nd|3rd|4th)"
                    + "\\s+(?:fiscal\\s+)?quarter)(?:\\s+(?:of\\s+)?(?:fiscal\\s+(?:year\\s+)?|fy\\s*)?(20\\d{2}))?\\b",
                    PeriodResolver::numberedQuarter),
            // the December quarter (calendar: the quarter ending that month)
            Rule.of("\\b(" + MONTHS + ")\\s+quarter(?:\\s+(?:of\\s+)?(20\\d{2}))?\\b", PeriodResolver::monthQuarter),
            Rule.of("\\b(?:last|latest|previous|prior|past|most\\s+recent)\\s+(?:reported\\s+)?(?:fiscal\\s+)?quarter\\b",
                    (m, c) -> c.fiscal().flatMap(f -> reported(f.lastQuarterEndBefore(c.asOf()), m, c))),
            Rule.of("\\b(?:this|current)\\s+(?:fiscal\\s+)?quarter\\b|\\bquarter\\s+to\\s+date\\b",
                    (m, c) -> c.fiscal().flatMap(f -> event(f.lastQuarterEndBefore(c.asOf()).plusDays(1), c.asOf(),
                            m, c))),
            Rule.of("\\b(?:last|previous|prior|latest|most\\s+recent)\\s+fiscal\\s+year\\b",
                    (m, c) -> c.fiscal().flatMap(f -> reported(lastYearEnd(f, c.asOf()), m, c))),
            Rule.of("\\b(?:this|current)\\s+fiscal\\s+year\\b|\\bfiscal\\s+year\\s+to\\s+date\\b",
                    (m, c) -> c.fiscal().flatMap(f -> event(
                            FiscalCalendar.yearStart(f.yearEndDate(f.fiscalYearOf(c.asOf()))), c.asOf(), m, c))),
            // fiscal 2026, fiscal year 2026, FY2026
            Rule.of("\\b(?:fiscal\\s+(?:year\\s+)?|fy\\s*)(20\\d{2})\\b",
                    (m, c) -> c.fiscal().flatMap(f -> reported(f.yearEndDate(Integer.parseInt(m.group(1))), m, c))),
            Rule.of("\\b(?:this|current)\\s+year\\b|\\byear\\s+to\\s+date\\b|\\bytd\\b",
                    (m, c) -> event(LocalDate.of(c.asOf().getYear(), 1, 1), c.asOf(), m, c)),
            Rule.of("\\b(this|last|previous|past)\\s+month\\b", PeriodResolver::relativeMonth),
            // November 2025, in November, last November, early / mid / late November
            Rule.of("\\b(?:(last|this|in|during|early|mid|late|end\\s+of|start\\s+of|beginning\\s+of)\\s+)"
                    + "(?:early\\s+|mid\\s+|late\\s+)?(" + MONTHS + ")(?:\\s+(?:of\\s+)?(20\\d{2}))?\\b"
                    + "|\\b(" + MONTHS + ")\\s+(20\\d{2})\\b", PeriodResolver::month),
            Rule.of("\\b(this|last|in\\s+the|during\\s+the|over\\s+the|in|during)\\s+(spring|summer|autumn|fall|winter)"
                    + "(?:\\s+(?:of\\s+)?(20\\d{2}))?\\b", PeriodResolver::season));

    private PeriodResolver() {
    }

    /**
     * @param fiscal the calendar of the question's companies (calendar quarters when no company is named); empty if
     *               unknown or the companies disagree, which leaves fiscal phrases unresolved
     */
    public static Optional<PeriodWindow> resolve(String text, LocalDate asOf, Optional<FiscalCalendar> fiscal) {
        Context context = new Context(asOf, fiscal);
        StringBuilder work = new StringBuilder(normalise(text));
        List<PeriodWindow> windows = new ArrayList<>();
        for (Rule rule : RULES) {
            Matcher matcher = rule.pattern().matcher(work);
            List<MatchResult> matches = new ArrayList<>();
            while (matcher.find()) {
                matches.add(matcher.toMatchResult());
            }
            for (MatchResult match : matches) {
                Optional<PeriodWindow> window = rule.resolve().apply(match, context);
                if (window.isEmpty()) {
                    return Optional.empty();   // a period we recognise but cannot place: do not guess
                }
                windows.add(window.get());
                work.replace(match.start(), match.end(), " ".repeat(match.end() - match.start()));
            }
        }
        if (windows.isEmpty() || windows.stream().anyMatch(w -> !w.sameDates(windows.getFirst()))) {
            return Optional.empty();
        }
        return Optional.of(windows.getFirst());
    }

    /** Lower case; hyphens and dashes become spaces ("second-quarter", "mid-November"). */
    static String normalise(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[-‐-―]", " ");
    }

    private static Optional<PeriodWindow> numberedQuarter(MatchResult m, Context c) {
        if (c.fiscal().isEmpty()) {
            return Optional.empty();
        }
        FiscalCalendar fiscal = c.fiscal().get();
        int quarter = m.group(1) != null ? Integer.parseInt(m.group(1))
                : m.group(2) != null ? Integer.parseInt(m.group(2)) : ORDINALS.get(m.group(3));
        LocalDate end;
        if (m.group(4) != null) {
            end = fiscal.quarterEnd(Integer.parseInt(m.group(4)), quarter);
        } else {
            int year = fiscal.fiscalYearOf(c.asOf());
            end = fiscal.quarterEnd(year, quarter);
            if (!end.isBefore(c.asOf())) {
                end = fiscal.quarterEnd(year - 1, quarter);
            }
        }
        return reported(end, m, c);
    }

    private static Optional<PeriodWindow> monthQuarter(MatchResult m, Context c) {
        Month month = month(m.group(1));
        YearMonth ym = m.group(2) != null ? YearMonth.of(Integer.parseInt(m.group(2)), month)
                : latestEnded(YearMonth.of(c.asOf().getYear(), month), 0, c.asOf());
        return reported(ym.atEndOfMonth(), m, c);
    }

    private static Optional<PeriodWindow> relativeMonth(MatchResult m, Context c) {
        YearMonth current = YearMonth.from(c.asOf());
        YearMonth ym = m.group(1).equals("this") ? current : current.minusMonths(1);
        return event(ym.atDay(1), ym.atEndOfMonth(), m, c);
    }

    private static Optional<PeriodWindow> month(MatchResult m, Context c) {
        boolean bare = m.group(4) != null;
        Month month = month(bare ? m.group(4) : m.group(2));
        String year = bare ? m.group(5) : m.group(3);
        YearMonth ym;
        if (year != null) {
            ym = YearMonth.of(Integer.parseInt(year), month);
        } else {
            YearMonth thisYear = YearMonth.of(c.asOf().getYear(), month);
            ym = "last".equals(m.group(1)) ? latestEnded(thisYear, 0, c.asOf()) : latestBegun(thisYear, c.asOf());
        }
        return event(ym.atDay(1), ym.atEndOfMonth(), m, c);
    }

    private static Optional<PeriodWindow> season(MatchResult m, Context c) {
        int startMonth = SEASON_START.get(m.group(2));
        YearMonth start;
        if (m.group(3) != null) {
            int year = Integer.parseInt(m.group(3));
            start = YearMonth.of(startMonth == 12 ? year - 1 : year, startMonth);
        } else {
            YearMonth thisYear = YearMonth.of(c.asOf().getYear(), startMonth);
            start = m.group(1).equals("last") ? latestEnded(thisYear, 2, c.asOf()) : latestBegun(thisYear, c.asOf());
        }
        return event(start.atDay(1), start.plusMonths(2).atEndOfMonth(), m, c);
    }

    /** {@code start} or a year earlier: the latest occurrence whose last month ({@code start + months}) has ended. */
    private static YearMonth latestEnded(YearMonth start, int months, LocalDate asOf) {
        return start.plusMonths(months).atEndOfMonth().isBefore(asOf) ? start : start.minusYears(1);
    }

    /** {@code start} or a year earlier: the latest occurrence that has begun. */
    private static YearMonth latestBegun(YearMonth start, LocalDate asOf) {
        return start.atDay(1).isAfter(asOf) ? start.minusYears(1) : start;
    }

    private static LocalDate lastYearEnd(FiscalCalendar fiscal, LocalDate asOf) {
        int year = fiscal.fiscalYearOf(asOf);
        LocalDate end = fiscal.yearEndDate(year);
        return end.isBefore(asOf) ? end : fiscal.yearEndDate(year - 1);
    }

    private static Month month(String name) {
        return name.equals("sept") ? Month.SEPTEMBER : Month.valueOf(name.toUpperCase(Locale.ROOT));
    }

    /** Empty if the period has not ended before {@code asOf}. */
    private static Optional<PeriodWindow> reported(LocalDate periodEnd, MatchResult m, Context c) {
        if (!periodEnd.isBefore(c.asOf())) {
            return Optional.empty();
        }
        LocalDate until = min(periodEnd.plusDays(REPORTING_DAYS), c.asOf());
        return Optional.of(new PeriodWindow(periodEnd.plusDays(1), until, Kind.REPORTED, m.group().strip()));
    }

    /** Empty if the period has not begun by {@code asOf}. */
    private static Optional<PeriodWindow> event(LocalDate start, LocalDate end, MatchResult m, Context c) {
        if (start.isAfter(c.asOf())) {
            return Optional.empty();
        }
        LocalDate until = min(end.plusDays(EVENT_DAYS), c.asOf());
        return Optional.of(new PeriodWindow(start, until, Kind.EVENT, m.group().strip()));
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
