package dev.sabih.ledgerlite.ledger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RuleService {
    private final LedgerRepository ledger;

    public RuleService(LedgerRepository ledger) {
        this.ledger = ledger;
    }

    /** Runs the current rules over every uncategorized transaction. Never overwrites a category a person chose. */
    @Transactional
    public int applyToUncategorized() {
        Categorizer categorizer = new Categorizer(ledger.rules());
        int updated = 0;
        for (LedgerRepository.Txn t : ledger.uncategorized()) {
            Long cat = categorizer.categorize(t.description());
            if (cat != null) updated += ledger.setCategory(t.id(), cat);
        }
        return updated;
    }
}
