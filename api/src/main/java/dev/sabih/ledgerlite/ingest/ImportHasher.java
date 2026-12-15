package dev.sabih.ledgerlite.ingest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Gives every parsed row a stable SHA-256 key so re-importing the same (or an overlapping) export adds nothing.
 * The key includes the row's occurrence number among identical rows in the same file: two real $2.10 coffees
 * on the same day stay two transactions, while importing that file twice still adds them only once.
 */
public final class ImportHasher {
    private ImportHasher() {}

    public static List<String> hashes(List<CsvParser.Row> rows) {
        Map<String, Integer> seen = new HashMap<>();
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        HexFormat hex = HexFormat.of();
        return rows.stream().map(r -> {
            String base = r.postedOn() + "|" + r.description().toLowerCase(Locale.ROOT) + "|" + r.amountCents();
            int occurrence = seen.merge(base, 1, Integer::sum);
            return hex.formatHex(sha.digest((base + "|" + occurrence).getBytes(StandardCharsets.UTF_8)));
        }).toList();
    }
}
