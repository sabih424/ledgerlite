package dev.sabih.ledgerlite.web;

import dev.sabih.ledgerlite.budget.BudgetService;
import dev.sabih.ledgerlite.ingest.ImportService;
import dev.sabih.ledgerlite.ledger.Categorizer;
import dev.sabih.ledgerlite.ledger.LedgerRepository;
import dev.sabih.ledgerlite.ledger.RuleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
@Validated
public class ApiController {
    public record Page<T>(List<T> items, long total, int page, int size) {}
    public record NewCategory(@NotBlank @Size(max = 60) String name) {}
    public record NewRule(@NotBlank @Size(max = 120) String pattern, @NotNull Long categoryId,
                          @Min(-1000) @Max(1000) int priority) {}
    public record CategoryChange(Long categoryId) {}
    public record BudgetLimit(@NotNull @PositiveOrZero Long limitCents) {}

    private final ImportService imports;
    private final LedgerRepository ledger;
    private final RuleService rules;
    private final BudgetService budgets;

    public ApiController(ImportService imports, LedgerRepository ledger, RuleService rules, BudgetService budgets) {
        this.imports = imports;
        this.ledger = ledger;
        this.rules = rules;
        this.budgets = budgets;
    }

    @PostMapping("/imports")
    public ResponseEntity<ImportService.ImportResult> importCsv(@RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) throw new BadRequest("file is empty");
        try (Reader r = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
            var result = imports.importCsv(file.getOriginalFilename() == null ? "upload.csv" : file.getOriginalFilename(), r);
            return ResponseEntity.status(HttpStatus.CREATED).body(result);
        }
    }

    @GetMapping("/categories")
    public List<LedgerRepository.Category> categories() {
        return ledger.categories();
    }

    @PostMapping("/categories")
    public ResponseEntity<Map<String, Object>> createCategory(@Valid @RequestBody NewCategory body) {
        long id = ledger.createCategory(body.name().trim());
        return ResponseEntity.created(URI.create("/api/categories/" + id)).body(Map.of("id", id, "name", body.name().trim()));
    }

    @GetMapping("/rules")
    public List<Categorizer.Rule> rules() {
        return ledger.rules();
    }

    @PostMapping("/rules")
    public ResponseEntity<Map<String, Object>> createRule(@Valid @RequestBody NewRule body) {
        requireCategory(body.categoryId());
        long id = ledger.createRule(body.pattern().trim().toLowerCase(), body.categoryId(), body.priority());
        return ResponseEntity.created(URI.create("/api/rules/" + id)).body(Map.of("id", id));
    }

    @DeleteMapping("/rules/{id}")
    public ResponseEntity<Void> deleteRule(@PathVariable long id) {
        if (ledger.deleteRule(id) == 0) throw new NotFound("rule " + id + " not found");
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/rules/apply")
    public Map<String, Integer> applyRules() {
        return Map.of("updated", rules.applyToUncategorized());
    }

    @GetMapping("/transactions")
    public Page<LedgerRepository.Txn> transactions(@RequestParam String month,
                                                   @RequestParam(required = false) Long categoryId,
                                                   @RequestParam(defaultValue = "false") boolean uncategorized,
                                                   @RequestParam(defaultValue = "0") @Min(0) int page,
                                                   @RequestParam(defaultValue = "50") @Min(1) @Max(500) int size) {
        YearMonth ym = parseMonth(month);
        var from = ym.atDay(1);
        var to = ym.plusMonths(1).atDay(1);
        return new Page<>(ledger.transactions(from, to, categoryId, uncategorized, size, (long) page * size),
                ledger.countTransactions(from, to, categoryId, uncategorized), page, size);
    }

    @PatchMapping("/transactions/{id}")
    public LedgerRepository.Txn recategorize(@PathVariable long id, @RequestBody CategoryChange body) {
        if (body.categoryId() != null) requireCategory(body.categoryId());
        if (ledger.setCategory(id, body.categoryId()) == 0) throw new NotFound("transaction " + id + " not found");
        return ledger.transaction(id).orElseThrow();
    }

    @PutMapping("/budgets/{month}/{categoryId}")
    public ResponseEntity<Void> setBudget(@PathVariable String month, @PathVariable long categoryId,
                                          @Valid @RequestBody BudgetLimit body) {
        requireCategory(categoryId);
        budgets.setBudget(parseMonth(month), categoryId, body.limitCents());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/budgets/{month}/{categoryId}")
    public ResponseEntity<Void> clearBudget(@PathVariable String month, @PathVariable long categoryId) {
        if (budgets.clearBudget(parseMonth(month), categoryId) == 0) throw new NotFound("no budget set");
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/summary")
    public BudgetService.MonthSummary summary(@RequestParam String month) {
        return budgets.summary(parseMonth(month));
    }

    private void requireCategory(long id) {
        if (!ledger.categoryExists(id)) throw new NotFound("category " + id + " not found");
    }

    static YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month);
        } catch (RuntimeException e) {
            throw new BadRequest("month must look like 2026-11, got \"" + month + "\"");
        }
    }

    static class BadRequest extends RuntimeException {
        BadRequest(String m) { super(m); }
    }

    static class NotFound extends RuntimeException {
        NotFound(String m) { super(m); }
    }
}
