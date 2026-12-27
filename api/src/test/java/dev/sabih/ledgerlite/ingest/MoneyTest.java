package dev.sabih.ledgerlite.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class MoneyTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "12.34|1234", "-12.34|-1234", "1,234.56|123456", "$12.34|1234", "-$12.34|-1234",
            "(12.34)|-1234", "0.1|10", "7|700", "+5.00|500", "  42.00 |4200", "0.01|1", "-0.01|-1"})
    void parsesBankFormatsToCents(String raw, long cents) {
        assertThat(Money.parseCents(raw)).isEqualTo(cents);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "abc", "12.345", "1.2.3", "--5", "12,34a", "$", "1234567890123", "92233720368547758.07"})
    void rejectsBadAmounts(String raw) {
        assertThatThrownBy(() -> Money.parseCents(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void neverUsesFloatingPoint() {
        // 0.1 + 0.2 != 0.3 in double; in cents it must be exact
        assertThat(Money.parseCents("0.10") + Money.parseCents("0.20")).isEqualTo(Money.parseCents("0.30"));
    }

    @Test
    void formatsCents() {
        assertThat(Money.format(123456)).isEqualTo("$1234.56");
        assertThat(Money.format(-5)).isEqualTo("-$0.05");
    }
}
