package dev.sabih.ledgerlite.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class CsvParserTest {
    private CsvParser.Result parse(String csv) throws Exception {
        return new CsvParser().parse(new StringReader(csv));
    }

    @Test
    void parsesSimpleFile() throws Exception {
        var r = parse("date,description,amount\n2026-11-03,NO FRILLS #3021,-54.20\n2026-11-04,PAYROLL,1500.00\n");
        assertThat(r.errors()).isEmpty();
        assertThat(r.rows()).containsExactly(
                new CsvParser.Row(2, LocalDate.of(2026, 11, 3), "NO FRILLS #3021", -5420),
                new CsvParser.Row(3, LocalDate.of(2026, 11, 4), "PAYROLL", 150000));
    }

    @Test
    void handlesQuotesCommasAndEscapedQuotes() throws Exception {
        var r = parse("Description,Amount,Date\n\"AMAZON.CA, \"\"PRIME\"\"\",\"-1,234.56\",11/05/2026\n");
        assertThat(r.errors()).isEmpty();
        assertThat(r.rows().getFirst().description()).isEqualTo("AMAZON.CA, \"PRIME\"");
        assertThat(r.rows().getFirst().amountCents()).isEqualTo(-123456);
        assertThat(r.rows().getFirst().postedOn()).isEqualTo(LocalDate.of(2026, 11, 5));
    }

    @Test
    void ignoresExtraColumnsBomAndBlankLines() throws Exception {
        var r = parse("﻿Posted Date,Card,Payee,Amount (CAD)\n2026-11-01,1234,PRESTO,-3.30\n\n");
        assertThat(r.rows()).hasSize(1);
        assertThat(r.rows().getFirst().description()).isEqualTo("PRESTO");
    }

    @Test
    void collectsBadRowsWithLineNumbersInsteadOfFailing() throws Exception {
        var r = parse("date,description,amount\n2026-13-01,X,-1\n2026-11-01,,-1\n2026-11-01,Y,abc\n"
                + "2026-11-01,\"open,-1\n2026-11-01\n2026-11-02,GOOD,-1.00\n02/30/2026,Z,-1\n2/30/2026,Z,-1\n");
        assertThat(r.rows()).hasSize(1);
        assertThat(r.errors()).extracting(CsvParser.RowError::line).containsExactly(2, 3, 4, 5, 6, 8, 9);
        assertThat(r.errors().get(0).reason()).contains("date");
        assertThat(r.errors().get(2).reason()).contains("amount");
        assertThat(r.errors().get(3).reason()).contains("quote");
    }

    @Test
    void collapsesWhitespaceInDescriptions() throws Exception {
        var r = parse("date,description,amount\n2026-11-01,  TIM    HORTONS  #12 ,-2.10\n");
        assertThat(r.rows().getFirst().description()).isEqualTo("TIM HORTONS #12");
    }

    @Test
    void rejectsMissingHeaderColumns() {
        assertThatThrownBy(() -> parse("when,what\n2026-11-01,x\n")).hasMessageContaining("header");
        assertThatThrownBy(() -> parse("")).hasMessageContaining("empty");
    }

    @Test
    void keepsTheFirstErrorsAndCountsAll() throws Exception {
        var r = parse("date,description,amount\n" + "x\n".repeat(60));
        assertThat(r.errors()).hasSize(CsvParser.MAX_ERRORS);
        assertThat(r.rejected()).isEqualTo(60);
    }

    @Test
    void refusesFilesWithTooManyRows() {
        assertThatThrownBy(() -> parse("date,description,amount\n" + "x\n".repeat(CsvParser.MAX_ROWS + 1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("more than");
    }
}
