package dev.sabih.ledgerlite.ledger;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LedgerRepository {
    public record Category(long id, String name) {}
    public record Txn(long id, LocalDate postedOn, String description, long amountCents, Long categoryId) {}

    private final JdbcClient jdbc;

    public LedgerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Category> categories() {
        return jdbc.sql("SELECT id, name FROM category ORDER BY name").query(Category.class).list();
    }

    public boolean categoryExists(long id) {
        return jdbc.sql("SELECT count(*) FROM category WHERE id = ?").param(id).query(Long.class).single() > 0;
    }

    public long createCategory(String name) {
        return jdbc.sql("INSERT INTO category (name) VALUES (?) RETURNING id").param(name).query(Long.class).single();
    }

    public List<Categorizer.Rule> rules() {
        return jdbc.sql("SELECT id, pattern, category_id, priority FROM merchant_rule ORDER BY priority DESC, id")
                .query(Categorizer.Rule.class).list();
    }

    public long createRule(String pattern, long categoryId, int priority) {
        return jdbc.sql("INSERT INTO merchant_rule (pattern, category_id, priority) VALUES (?, ?, ?) RETURNING id")
                .params(pattern, categoryId, priority).query(Long.class).single();
    }

    public int deleteRule(long id) {
        return jdbc.sql("DELETE FROM merchant_rule WHERE id = ?").param(id).update();
    }

    public List<Txn> transactions(LocalDate from, LocalDate to, Long categoryId, boolean uncategorizedOnly,
                                  int limit, long offset) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, posted_on, description, amount_cents, category_id FROM txn WHERE posted_on >= ? AND posted_on < ?");
        if (uncategorizedOnly) sql.append(" AND category_id IS NULL");
        else if (categoryId != null) sql.append(" AND category_id = ").append(categoryId.longValue());
        sql.append(" ORDER BY posted_on DESC, id DESC LIMIT ? OFFSET ?");
        return jdbc.sql(sql.toString()).params(from, to, limit, offset).query(Txn.class).list();
    }

    public long countTransactions(LocalDate from, LocalDate to, Long categoryId, boolean uncategorizedOnly) {
        StringBuilder sql = new StringBuilder("SELECT count(*) FROM txn WHERE posted_on >= ? AND posted_on < ?");
        if (uncategorizedOnly) sql.append(" AND category_id IS NULL");
        else if (categoryId != null) sql.append(" AND category_id = ").append(categoryId.longValue());
        return jdbc.sql(sql.toString()).params(from, to).query(Long.class).single();
    }

    public Optional<Txn> transaction(long id) {
        return jdbc.sql("SELECT id, posted_on, description, amount_cents, category_id FROM txn WHERE id = ?")
                .param(id).query(Txn.class).optional();
    }

    public int setCategory(long txnId, Long categoryId) {
        return jdbc.sql("UPDATE txn SET category_id = ? WHERE id = ?").params(categoryId, txnId).update();
    }

    public List<Txn> uncategorized() {
        return jdbc.sql("SELECT id, posted_on, description, amount_cents, category_id FROM txn WHERE category_id IS NULL")
                .query(Txn.class).list();
    }
}
