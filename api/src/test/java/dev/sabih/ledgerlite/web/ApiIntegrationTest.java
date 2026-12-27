package dev.sabih.ledgerlite.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.sabih.ledgerlite.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** End-to-end API tests against a real PostgreSQL in Docker (Testcontainers); each test rolls back. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ApiIntegrationTest {
    @Autowired WebApplicationContext ctx;
    @Autowired JdbcClient jdbc;
    MockMvc mvc;

    static final String NOV = """
            date,description,amount
            2026-11-01,PAYROLL ACME INC,2500.00
            2026-11-02,NO FRILLS #3021,-54.20
            2026-11-03,UBER EATS TORONTO,-31.75
            2026-11-03,UBER TRIP 8823,-18.40
            2026-11-04,TIM HORTONS #12,-2.10
            2026-11-04,TIM HORTONS #12,-2.10
            2026-11-05,MYSTERY SHOP,-40.00
            2026-11-06,LOBLAWS REFUND,12.00
            2026-13-01,BAD DATE,-1.00
            """;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
    }

    private MockMultipartFile file(String body) {
        return new MockMultipartFile("file", "nov.csv", "text/csv", body.getBytes(StandardCharsets.UTF_8));
    }

    private long categoryId(String name) {
        return jdbc.sql("SELECT id FROM category WHERE name = ?").param(name).query(Long.class).single();
    }

    @Test
    void importStoresRowsCategorizesAndReportsBadLines() throws Exception {
        mvc.perform(multipart("/api/imports").file(file(NOV)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rowsTotal").value(9))
                .andExpect(jsonPath("$.inserted").value(8))
                .andExpect(jsonPath("$.duplicates").value(0))
                .andExpect(jsonPath("$.rejected").value(1))
                .andExpect(jsonPath("$.categorized").value(7))
                .andExpect(jsonPath("$.errors[0].line").value(10));
    }

    @Test
    void reImportingTheSameFileAddsNothing() throws Exception {
        mvc.perform(multipart("/api/imports").file(file(NOV))).andExpect(jsonPath("$.inserted").value(8));
        mvc.perform(multipart("/api/imports").file(file(NOV)))
                .andExpect(jsonPath("$.inserted").value(0))
                .andExpect(jsonPath("$.duplicates").value(8));
        long count = jdbc.sql("SELECT count(*) FROM txn").query(Long.class).single();
        org.assertj.core.api.Assertions.assertThat(count).isEqualTo(8);
    }

    @Test
    void overlappingExportOnlyAddsNewRows() throws Exception {
        mvc.perform(multipart("/api/imports").file(file(NOV)));
        String overlap = "date,description,amount\n2026-11-05,MYSTERY SHOP,-40.00\n2026-11-07,PRESTO,-3.30\n";
        mvc.perform(multipart("/api/imports").file(file(overlap)))
                .andExpect(jsonPath("$.inserted").value(1))
                .andExpect(jsonPath("$.duplicates").value(1));
    }

    @Test
    void summaryAddsUpSpendingIncomeAndBudgets() throws Exception {
        mvc.perform(multipart("/api/imports").file(file(NOV)));
        long dining = categoryId("Dining");
        mvc.perform(put("/api/budgets/2026-11/" + dining).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitCents\": 3000}")).andExpect(status().isNoContent());

        // Dining = 31.75 + 2.10 + 2.10 = 35.95 > 30.00 budget
        mvc.perform(get("/api/summary").param("month", "2026-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incomeCents").value(251200))
                .andExpect(jsonPath("$.spendingCents").value(14855))
                .andExpect(jsonPath("$.uncategorizedCents").value(4000))
                .andExpect(jsonPath("$.categories[?(@.name=='Dining')].spentCents").value(3595))
                .andExpect(jsonPath("$.categories[?(@.name=='Dining')].remainingCents").value(-595))
                .andExpect(jsonPath("$.categories[?(@.name=='Dining')].overBudget").value(true))
                // refund lowers grocery spend: 54.20 - 12.00
                .andExpect(jsonPath("$.categories[?(@.name=='Groceries')].spentCents").value(4220));
    }

    @Test
    void budgetsAreUpdatedInPlaceAndCanBeCleared() throws Exception {
        long rent = categoryId("Rent");
        for (String v : new String[] {"100000", "120000"}) {
            mvc.perform(put("/api/budgets/2026-12/" + rent).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"limitCents\": " + v + "}")).andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/summary").param("month", "2026-12"))
                .andExpect(jsonPath("$.categories[?(@.name=='Rent')].limitCents").value(120000));
        mvc.perform(delete("/api/budgets/2026-12/" + rent)).andExpect(status().isNoContent());
        mvc.perform(delete("/api/budgets/2026-12/" + rent)).andExpect(status().isNotFound());
    }

    @Test
    void manualRecategorizeAndRuleBackfill() throws Exception {
        mvc.perform(multipart("/api/imports").file(file(NOV)));
        long shopping = categoryId("Shopping");
        mvc.perform(post("/api/rules").contentType(MediaType.APPLICATION_JSON)
                .content("{\"pattern\": \"Mystery\", \"categoryId\": " + shopping + ", \"priority\": 1}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/rules/apply")).andExpect(jsonPath("$.updated").value(1));
        mvc.perform(get("/api/transactions").param("month", "2026-11").param("uncategorized", "true"))
                .andExpect(jsonPath("$.total").value(0));

        long txnId = jdbc.sql("SELECT id FROM txn WHERE description = 'UBER TRIP 8823'").query(Long.class).single();
        mvc.perform(patch("/api/transactions/" + txnId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\": " + categoryId("Entertainment") + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(categoryId("Entertainment")));
    }

    @Test
    void transactionsArePagedNewestFirst() throws Exception {
        mvc.perform(multipart("/api/imports").file(file(NOV)));
        mvc.perform(get("/api/transactions").param("month", "2026-11").param("size", "3").param("page", "0"))
                .andExpect(jsonPath("$.total").value(8))
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].description").value("LOBLAWS REFUND"));
        mvc.perform(get("/api/transactions").param("month", "2026-11").param("size", "3").param("page", "2"))
                .andExpect(jsonPath("$.items", hasSize(2)));
        // page * size is past the int range here: an empty page, not a negative OFFSET.
        mvc.perform(get("/api/transactions").param("month", "2026-11").param("size", "500").param("page", "5000000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/transactions").param("month", "2026-11")
                        .param("categoryId", String.valueOf(categoryId("Dining"))))
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void errorsComeBackAsProblemJson() throws Exception {
        mvc.perform(get("/api/summary").param("month", "nov"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("2026-11")));
        mvc.perform(multipart("/api/imports").file(file("foo,bar\n1,2\n")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("header")));
        mvc.perform(patch("/api/transactions/999999").contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\": null}")).andExpect(status().isNotFound());
        mvc.perform(put("/api/budgets/2026-11/" + categoryId("Rent")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"limitCents\": -5}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/rules").contentType(MediaType.APPLICATION_JSON)
                .content("{\"pattern\": \"x\", \"categoryId\": 424242, \"priority\": 0}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/transactions").param("month", "2026-11").param("size", "9999"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void duplicateRulePatternIsAConflict() throws Exception {
        mvc.perform(post("/api/rules").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pattern\": \"NETFLIX\", \"categoryId\": " + categoryId("Entertainment") + ", \"priority\": 0}"))
                .andExpect(status().isConflict());
    }

    @Test
    void answersOnlyRequestsForItsOwnNames() throws Exception {
        MockMvc filtered = MockMvcBuilders.webAppContextSetup(ctx).addFilters(ctx.getBean(LocalRequestFilter.class)).build();
        filtered.perform(get("/api/categories").header("Host", "localhost:8081")).andExpect(status().isOk());
        filtered.perform(get("/api/categories").header("Host", "other.example")).andExpect(status().isForbidden());
        filtered.perform(multipart("/api/imports").file(file(NOV))
                        .header("Host", "localhost:8081").header("Origin", "https://other.example"))
                .andExpect(status().isForbidden());
    }

    @Test
    void refusesHugeAmountsAsBadLines() throws Exception {
        String csv = "date,description,amount\n2026-11-01,A," + "9".repeat(100_000) + "\n2026-11-02,B,-1.00\n";
        mvc.perform(multipart("/api/imports").file(file(csv)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inserted").value(1))
                .andExpect(jsonPath("$.rejected").value(1));
    }
}
