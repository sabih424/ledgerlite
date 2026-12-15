package dev.sabih.ledgerlite.ingest;

import dev.sabih.ledgerlite.ledger.Categorizer;
import dev.sabih.ledgerlite.ledger.LedgerRepository;
import java.io.IOException;
import java.io.Reader;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Parses, deduplicates, categorizes and stores one CSV export in a single database transaction. */
@Service
public class ImportService {
    public record ImportResult(long batchId, int rowsTotal, int inserted, int duplicates, int rejected,
                               int categorized, List<CsvParser.RowError> errors) {}

    static final int BATCH_SIZE = 1000;
    private static final int MAX_ERRORS_RETURNED = 50;

    private final JdbcTemplate jdbc;
    private final LedgerRepository ledger;

    public ImportService(JdbcTemplate jdbc, LedgerRepository ledger) {
        this.jdbc = jdbc;
        this.ledger = ledger;
    }

    @Transactional
    public ImportResult importCsv(String filename, Reader csv) throws IOException {
        CsvParser.Result parsed = new CsvParser().parse(csv);
        List<CsvParser.Row> rows = parsed.rows();
        List<String> hashes = ImportHasher.hashes(rows);
        Categorizer categorizer = new Categorizer(ledger.rules());
        List<Long> categories = new ArrayList<>(rows.size());
        for (CsvParser.Row r : rows) categories.add(categorizer.categorize(r.description()));

        int total = rows.size() + parsed.errors().size();
        Long batchId = jdbc.queryForObject(
                "INSERT INTO import_batch (filename, rows_total, rows_inserted, rows_duplicate, rows_rejected) "
                        + "VALUES (?, ?, 0, 0, ?) RETURNING id",
                Long.class, filename, total, parsed.errors().size());

        int inserted = 0;
        int categorized = 0;
        String sql = "INSERT INTO txn (posted_on, description, amount_cents, category_id, import_hash, import_batch_id) "
                + "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (import_hash) DO NOTHING";
        for (int start = 0; start < rows.size(); start += BATCH_SIZE) {
            int end = Math.min(start + BATCH_SIZE, rows.size());
            List<Integer> idx = new ArrayList<>();
            for (int i = start; i < end; i++) idx.add(i);
            int[][] counts = jdbc.batchUpdate(sql, idx, idx.size(), (PreparedStatement ps, Integer i) -> {
                CsvParser.Row r = rows.get(i);
                ps.setDate(1, Date.valueOf(r.postedOn()));
                ps.setString(2, r.description());
                ps.setLong(3, r.amountCents());
                Long cat = categories.get(i);
                if (cat == null) ps.setNull(4, Types.BIGINT); else ps.setLong(4, cat);
                ps.setString(5, hashes.get(i));
                ps.setLong(6, batchId);
            });
            int k = start;
            for (int[] chunk : counts) {
                for (int c : chunk) {
                    if (c == 1) {
                        inserted++;
                        if (categories.get(k) != null) categorized++;
                    }
                    k++;
                }
            }
        }
        int duplicates = rows.size() - inserted;
        jdbc.update("UPDATE import_batch SET rows_inserted = ?, rows_duplicate = ? WHERE id = ?",
                inserted, duplicates, batchId);
        List<CsvParser.RowError> errors = parsed.errors().size() > MAX_ERRORS_RETURNED
                ? parsed.errors().subList(0, MAX_ERRORS_RETURNED) : parsed.errors();
        return new ImportResult(batchId, total, inserted, duplicates, parsed.errors().size(), categorized, errors);
    }
}
