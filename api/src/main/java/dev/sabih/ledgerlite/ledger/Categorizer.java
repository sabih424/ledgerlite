package dev.sabih.ledgerlite.ledger;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Picks a category for a transaction description from merchant rules.
 * Rules match by case-insensitive substring; higher priority wins, then the longer (more specific) pattern,
 * so "uber eats" (Dining) beats "uber" (Transit).
 */
public final class Categorizer {
    public record Rule(long id, String pattern, long categoryId, int priority) {}

    private final List<Rule> ordered;

    public Categorizer(List<Rule> rules) {
        this.ordered = rules.stream()
                .sorted(Comparator.comparingInt(Rule::priority).reversed()
                        .thenComparing(r -> -r.pattern().length())
                        .thenComparingLong(Rule::id))
                .map(r -> new Rule(r.id(), r.pattern().toLowerCase(Locale.ROOT), r.categoryId(), r.priority()))
                .toList();
    }

    /** Returns the category id, or null when no rule matches. */
    public Long categorize(String description) {
        String d = description.toLowerCase(Locale.ROOT);
        for (Rule r : ordered) {
            if (d.contains(r.pattern())) return r.categoryId();
        }
        return null;
    }
}
