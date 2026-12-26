package dev.sabih.ledgerlite.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LocalRequestsTest {
    private static final Set<String> NAMES = Set.of("localhost", "127.0.0.1", "[::1]");

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "localhost:8081, -, true", "localhost, http://localhost:5174, true", "127.0.0.1:8081, -, true",
            "[::1]:8081, http://[::1]:5174, true", "LOCALHOST:8081, -, true",
            "other.example:8081, -, false", "localhost:8081, https://other.example, false",
            "localhost:8081, null, false", "-, -, false", "localhost.other.example, -, false"})
    void acceptsOnlyItsOwnNames(String host, String origin, boolean ok) {
        assertThat(LocalRequests.allowed(host, origin, NAMES)).isEqualTo(ok);
    }
}
