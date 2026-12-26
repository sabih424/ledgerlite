package dev.sabih.ledgerlite.ingest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads a bank CSV export with a header row containing date, description and amount columns
 * (in any order, extra columns ignored). Handles quoted fields, escaped quotes and commas inside quotes.
 * Bad rows are collected as errors instead of failing the whole file.
 */
public final class CsvParser {
    public record Row(int line, LocalDate postedOn, String description, long amountCents) {}
    public record RowError(int line, String reason) {}
    public record Result(List<Row> rows, List<RowError> errors) {}

    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            // STRICT, or 02/30/2026 is quietly read as Feb 28 instead of being reported.
            DateTimeFormatter.ofPattern("M/d/uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT));

    public Result parse(Reader input) throws IOException {
        List<Row> rows = new ArrayList<>();
        List<RowError> errors = new ArrayList<>();
        BufferedReader reader = new BufferedReader(input);
        String headerLine = reader.readLine();
        if (headerLine == null) throw new IllegalArgumentException("file is empty");
        if (headerLine.startsWith("﻿")) headerLine = headerLine.substring(1);
        List<String> header = splitLine(headerLine);
        int dateCol = find(header, "date", "posted", "posted date", "transaction date");
        int descCol = find(header, "description", "merchant", "details", "payee");
        int amountCol = find(header, "amount", "cad", "amount (cad)");
        if (dateCol < 0 || descCol < 0 || amountCol < 0) {
            throw new IllegalArgumentException("header must have date, description and amount columns, got: " + header);
        }
        int needed = Math.max(dateCol, Math.max(descCol, amountCol)) + 1;

        String line;
        int lineNo = 1;
        while ((line = reader.readLine()) != null) {
            lineNo++;
            if (line.isBlank()) continue;
            List<String> fields;
            try {
                fields = splitLine(line);
            } catch (IllegalArgumentException e) {
                errors.add(new RowError(lineNo, e.getMessage()));
                continue;
            }
            if (fields.size() < needed) {
                errors.add(new RowError(lineNo, "expected at least " + needed + " columns, got " + fields.size()));
                continue;
            }
            String desc = fields.get(descCol).trim().replaceAll("\\s+", " ");
            if (desc.isEmpty()) {
                errors.add(new RowError(lineNo, "description is empty"));
                continue;
            }
            if (desc.length() > 255) desc = desc.substring(0, 255);
            LocalDate date;
            try {
                date = parseDate(fields.get(dateCol).trim());
            } catch (IllegalArgumentException e) {
                errors.add(new RowError(lineNo, e.getMessage()));
                continue;
            }
            long cents;
            try {
                cents = Money.parseCents(fields.get(amountCol));
            } catch (IllegalArgumentException | ArithmeticException e) {
                errors.add(new RowError(lineNo, e.getMessage()));
                continue;
            }
            rows.add(new Row(lineNo, date, desc, cents));
        }
        return new Result(rows, errors);
    }

    static LocalDate parseDate(String s) {
        for (DateTimeFormatter f : DATE_FORMATS) {
            try {
                return LocalDate.parse(s, f);
            } catch (DateTimeParseException ignored) {
                // try the next format
            }
        }
        throw new IllegalArgumentException("not a valid date: \"" + s + "\"");
    }

    private static int find(List<String> header, String... names) {
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i).trim().toLowerCase(Locale.ROOT);
            for (String n : names) if (h.equals(n)) return i;
        }
        return -1;
    }

    /** RFC 4180 style split of one line. Quoted fields may contain commas and doubled quotes. */
    static List<String> splitLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        if (inQuotes) throw new IllegalArgumentException("unclosed quote");
        out.add(cur.toString());
        return out;
    }
}
