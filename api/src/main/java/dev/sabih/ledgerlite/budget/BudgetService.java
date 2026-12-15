package dev.sabih.ledgerlite.budget;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class BudgetService {
    /** spentCents is net money out for the month (refunds reduce it); limitCents is null when no budget is set. */
    public record CategoryLine(long categoryId, String name, long spentCents, Long limitCents,
                               Long remainingCents, boolean overBudget, long txnCount) {}
    public record MonthSummary(String month, long incomeCents, long spendingCents, long uncategorizedCents,
                               List<CategoryLine> categories) {}

    private final JdbcClient jdbc;

    public BudgetService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void setBudget(YearMonth month, long categoryId, long limitCents) {
        jdbc.sql("""
                INSERT INTO budget (category_id, month, limit_cents) VALUES (?, ?, ?)
                ON CONFLICT (category_id, month) DO UPDATE SET limit_cents = EXCLUDED.limit_cents
                """).params(categoryId, month.atDay(1), limitCents).update();
    }

    public int clearBudget(YearMonth month, long categoryId) {
        return jdbc.sql("DELETE FROM budget WHERE category_id = ? AND month = ?")
                .params(categoryId, month.atDay(1)).update();
    }

    public MonthSummary summary(YearMonth month) {
        LocalDate start = month.atDay(1);
        LocalDate end = month.plusMonths(1).atDay(1);
        List<CategoryLine> lines = jdbc.sql("""
                SELECT c.id, c.name,
                       COALESCE(-SUM(t.amount_cents), 0) AS net_out,
                       b.limit_cents,
                       COUNT(t.id) AS txn_count
                FROM category c
                LEFT JOIN txn t ON t.category_id = c.id AND t.posted_on >= ? AND t.posted_on < ?
                LEFT JOIN budget b ON b.category_id = c.id AND b.month = ?
                GROUP BY c.id, c.name, b.limit_cents
                ORDER BY c.name
                """).params(start, end, start).query((rs, i) -> {
            long spent = Math.max(0, rs.getLong("net_out"));
            Long limit = rs.getObject("limit_cents") == null ? null : rs.getLong("limit_cents");
            Long remaining = limit == null ? null : limit - spent;
            return new CategoryLine(rs.getLong("id"), rs.getString("name"), spent, limit, remaining,
                    limit != null && spent > limit, rs.getLong("txn_count"));
        }).list();

        Totals totals = jdbc.sql("""
                SELECT COALESCE(SUM(amount_cents) FILTER (WHERE amount_cents > 0), 0) AS income,
                       COALESCE(-SUM(amount_cents) FILTER (WHERE amount_cents < 0), 0) AS spending,
                       COALESCE(-SUM(amount_cents) FILTER (WHERE amount_cents < 0 AND category_id IS NULL), 0) AS uncat
                FROM txn WHERE posted_on >= ? AND posted_on < ?
                """).params(start, end)
                .query((rs, i) -> new Totals(rs.getLong("income"), rs.getLong("spending"), rs.getLong("uncat")))
                .single();
        return new MonthSummary(month.toString(), totals.income, totals.spending, totals.uncat, lines);
    }

    private record Totals(long income, long spending, long uncat) {}
}
