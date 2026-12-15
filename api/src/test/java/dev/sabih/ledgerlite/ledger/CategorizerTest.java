package dev.sabih.ledgerlite.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class CategorizerTest {
    private static final long TRANSIT = 1, DINING = 2, GROCERIES = 3;

    private final Categorizer c = new Categorizer(List.of(
            new Categorizer.Rule(1, "uber", TRANSIT, 5),
            new Categorizer.Rule(2, "UBER EATS", DINING, 20),
            new Categorizer.Rule(3, "metro", GROCERIES, 5)));

    @Test
    void higherPriorityWins() {
        assertThat(c.categorize("UBER EATS TORONTO")).isEqualTo(DINING);
        assertThat(c.categorize("UBER TRIP 8823")).isEqualTo(TRANSIT);
    }

    @Test
    void matchingIsCaseInsensitive() {
        assertThat(c.categorize("Metro #404")).isEqualTo(GROCERIES);
    }

    @Test
    void returnsNullWhenNothingMatches() {
        assertThat(c.categorize("SOME NEW SHOP")).isNull();
    }

    @Test
    void longerPatternWinsAtEqualPriority() {
        var tie = new Categorizer(List.of(
                new Categorizer.Rule(1, "go", TRANSIT, 0),
                new Categorizer.Rule(2, "go grocer", GROCERIES, 0)));
        assertThat(tie.categorize("GO GROCER EAST")).isEqualTo(GROCERIES);
    }
}
