package dev.sabih.ledgerlite.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImportHasherTest {
    private static CsvParser.Row row(String d, long c) {
        return new CsvParser.Row(0, LocalDate.of(2026, 11, 1), d, c);
    }

    @Test
    void identicalRowsInOneFileGetDifferentKeys() {
        var h = ImportHasher.hashes(List.of(row("TIM HORTONS", -210), row("TIM HORTONS", -210)));
        assertThat(h.get(0)).isNotEqualTo(h.get(1));
    }

    @Test
    void sameFileGivesSameKeysEveryTime() {
        var rows = List.of(row("A", -1), row("A", -1), row("B", -2));
        assertThat(ImportHasher.hashes(rows)).isEqualTo(ImportHasher.hashes(rows));
    }

    @Test
    void caseDoesNotChangeKey() {
        assertThat(ImportHasher.hashes(List.of(row("Presto", -330))))
                .isEqualTo(ImportHasher.hashes(List.of(row("PRESTO", -330))));
    }

    @Test
    void keysAre64HexChars() {
        assertThat(ImportHasher.hashes(List.of(row("X", 1))).getFirst()).matches("[0-9a-f]{64}");
    }
}
