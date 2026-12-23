package com.erp;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Runs against a real PostgreSQL database and checks the accounting invariants after every test. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ApiTest.CleanDatabase.class)
abstract class ApiTest {
    static final LocalDate TODAY = LocalDate.now();
    private static int counter;

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    JdbcClient jdbc;

    private final Map<String, String> tokens = new HashMap<>();
    long warehouse;

    @TestConfiguration
    static class CleanDatabase {
        @Bean
        FlywayMigrationStrategy cleanFirst() {
            return (Flyway flyway) -> {
                String db = JdbcClient.create(flyway.getConfiguration().getDataSource()).sql("select current_database()").query(String.class).single();
                if (!db.contains("test")) throw new IllegalStateException("Refusing to clean " + db + ": the name must contain 'test'");
                flyway.clean();
                flyway.migrate();
            };
        }
    }

    record Reply(int status, JsonNode body, String cookie) {
        Reply expect(int expected) {
            assertThat(status).as(String.valueOf(body)).isEqualTo(expected);
            return this;
        }

        Reply rejected(String message) {
            expect(422);
            assertThat(text("detail")).contains(message);
            return this;
        }

        long id() {
            return body.get("id").asLong();
        }

        String text(String field) {
            return body.get(field).asString();
        }

        BigDecimal number(String field) {
            return body.get(field).decimalValue();
        }
    }

    @BeforeEach
    void createWarehouse() {
        warehouse = post("/api/warehouses", Map.of("code", unique("W"), "name", "Test warehouse", "active", true)).expect(201).id();
    }

    @AfterEach
    void booksMatchDocuments() {
        assertThat(sum("select sum(debit - credit) from journal_line")).as("debits equal credits").isEqualByComparingTo("0");
        assertThat(balance("ACCOUNTS_RECEIVABLE")).as("receivables")
                .isEqualByComparingTo(sum("select sum(total - amount_paid) from invoice where kind = 'CUSTOMER' and status <> 'VOID'"));
        assertThat(balance("ACCOUNTS_PAYABLE")).as("payables")
                .isEqualByComparingTo(sum("select -sum(total - amount_paid) from invoice where kind = 'SUPPLIER' and status <> 'VOID'"));
        assertThat(balance("INVENTORY")).as("inventory").isEqualByComparingTo(sum("select sum(stock_value) from product"));
        assertThat(balance("WORK_IN_PROGRESS")).as("work in progress")
                .isEqualByComparingTo(sum("select sum(material_cost) from work_order where status = 'IN_PROGRESS'"));
        assertThat(balance("GOODS_RECEIVED_NOT_INVOICED")).as("received, not invoiced").isEqualByComparingTo(sum("""
                select -sum(round(fulfilled_qty * unit_price * (1 - discount_pct / 100), 2) - invoiced_net) from purchase_order_line"""));
        assertThat(sum("""
                select count(*) from product p where p.on_hand <>
                  (select coalesce(sum(quantity), 0) from stock_level s where s.product_id = p.id)
                or p.stock_value <> (select coalesce(sum(value), 0) from stock_movement m where m.product_id = p.id)"""))
                .as("products whose stock does not add up").isEqualByComparingTo("0");
    }

    BigDecimal sum(String sql, Object... params) {
        return jdbc.sql("select coalesce((" + sql + "), 0)").params(params).query(BigDecimal.class).single();
    }

    /** Debit balance of an account. */
    BigDecimal balance(String key) {
        return sum("select sum(l.debit - l.credit) from journal_line l join account a on a.id = l.account_id where a.system_key = ?", key);
    }

    long account(String key) {
        return jdbc.sql("select id from account where system_key = ?").param(key).query(Long.class).single();
    }

    static synchronized String unique(String prefix) {
        return prefix + "-" + ++counter;
    }

    Reply get(String url) {
        return call("admin", HttpMethod.GET, url, null);
    }

    Reply post(String url, Object body) {
        return call("admin", HttpMethod.POST, url, body);
    }

    Reply put(String url, Object body) {
        return call("admin", HttpMethod.PUT, url, body);
    }

    Reply call(String user, HttpMethod method, String url, Object body) {
        return send(user == null ? null : tokens.computeIfAbsent(user, this::login), method, url, body, null);
    }

    Reply send(String token, HttpMethod method, String url, Object body, String refreshCookie) {
        try {
            var r = request(method, url);
            if (token != null) r.header("Authorization", "Bearer " + token);
            if (refreshCookie != null) r.cookie(new jakarta.servlet.http.Cookie("erp_refresh", refreshCookie));
            if (body != null) r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
            var res = mvc.perform(r).andReturn().getResponse();
            String text = res.getContentAsString();
            var cookie = res.getCookie("erp_refresh");
            return new Reply(res.getStatus(), text.isEmpty() ? null : json.readTree(text), cookie == null ? null : cookie.getValue());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private String login(String user) {
        return send(null, HttpMethod.POST, "/api/auth/login", Map.of("username", user, "password", user + "-password"), null)
                .expect(200).text("accessToken");
    }

    /** Creates a user whose password is the name followed by "-password". */
    String user(String... permissions) {
        String name = unique("user").toLowerCase();
        long role = post("/api/roles", Map.of("name", name, "permissions", permissions)).expect(201).id();
        post("/api/users", Map.of("username", name, "fullName", name, "enabled", true, "password", name + "-password",
                "roleIds", List.of(role))).expect(201);
        return name;
    }

    long partner(String kind, Object creditLimit) {
        Map<String, Object> in = new HashMap<>(Map.of("name", unique(kind), "paymentTermsDays", 30, "active", true));
        in.put("creditLimit", creditLimit);
        return post("/api/" + kind, in).expect(201).id();
    }

    long product(String type) {
        String sku = unique("SKU");
        return post("/api/products", Map.of("sku", sku, "name", sku, "type", type, "unit", "pcs", "salePrice", 100, "purchasePrice", 10,
                "taxRate", 20, "reorderLevel", 0, "active", true)).expect(201).id();
    }

    long stocked(String quantity, String unitCost) {
        long p = product("GOODS");
        post("/api/inventory/adjustments", Map.of("productId", p, "warehouseId", warehouse, "date", TODAY, "quantity", quantity,
                "unitCost", unitCost, "opening", true, "note", "test")).expect(204);
        return p;
    }

    static Map<String, Object> line(long product, String quantity, String price) {
        return Map.of("productId", product, "quantity", quantity, "unitPrice", price, "discountPct", 0, "taxRate", 20);
    }

    Reply order(String kind, long partner, List<Map<String, Object>> lines) {
        return post("/api/" + kind, Map.of("partnerId", partner, "warehouseId", warehouse, "orderDate", TODAY, "lines", lines)).expect(201);
    }

    static Map<String, Object> fulfil(Reply order, String... quantities) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int i = 0; i < quantities.length; i++) {
            lines.add(Map.of("lineId", order.body().get("lines").get(i).get("id").asLong(), "quantity", quantities[i]));
        }
        return Map.of("date", TODAY, "lines", lines);
    }

    long invoice(String kind, long order) {
        return post("/api/" + kind + "/" + order + "/invoice", Map.of("date", TODAY)).expect(201).id();
    }

    Reply pay(long invoice, Object amount) {
        return post("/api/payments", Map.of("invoiceId", invoice, "accountId", account("BANK"), "paymentDate", TODAY, "amount", amount,
                "method", "BANK_TRANSFER"));
    }
}
