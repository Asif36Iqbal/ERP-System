package com.erp;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

class TradeTest extends ApiTest {

    @Test
    void saleFromOrderToPayment() {
        long goods = stocked("10", "40"), service = product("SERVICE");
        var o = order("sales-orders", partner("customers", null), List.of(line(goods, "6", "100"), line(service, "2", "50")));
        String url = "/api/sales-orders/" + o.id();
        assertThat(o.number("total")).isEqualByComparingTo("840"); // 700 + 20 % tax

        post(url + "/ship", fulfil(o, "1", "0")).rejected("confirmed");
        post(url + "/confirm", null).expect(200);
        put(url, Map.of("partnerId", 1, "warehouseId", warehouse, "orderDate", TODAY, "lines", List.of(line(goods, "1", "1")))).rejected("draft");

        assertThat(post(url + "/ship", fulfil(o, "4", "2")).expect(200).text("status")).isEqualTo("PARTIALLY_FULFILLED");
        long first = invoice("sales-orders", o.id());
        assertThat(get("/api/invoices/" + first).number("total")).isEqualByComparingTo("600");
        post(url + "/invoice", Map.of("date", TODAY)).rejected("nothing to invoice");
        post(url + "/ship", fulfil(o, "3", "0")).rejected("Only 2");
        post(url + "/cancel", null).rejected("cannot be cancelled");

        assertThat(post(url + "/ship", fulfil(o, "2", "0")).expect(200).text("status")).isEqualTo("FULFILLED");
        long second = invoice("sales-orders", o.id());
        assertThat(get("/api/invoices/" + second).number("total")).isEqualByComparingTo("240");

        pay(first, "700").rejected("more than the open balance");
        pay(first, "100").expect(201);
        assertThat(get("/api/invoices/" + first).text("status")).isEqualTo("PARTIALLY_PAID");
        long payment = pay(first, "500").expect(201).id();
        assertThat(get("/api/invoices/" + first).text("status")).isEqualTo("PAID");

        post("/api/invoices/" + first + "/void", null).rejected("Void the payments");
        post("/api/payments/" + payment + "/void", null).expect(200);
        post("/api/payments/" + payment + "/void", null).rejected("already void");
        assertThat(get("/api/invoices/" + first).number("balance")).isEqualByComparingTo("500");
        assertThat(sum("select on_hand from product where id = ?", goods)).isEqualByComparingTo("4");
        assertThat(sum("select stock_value from product where id = ?", goods)).isEqualByComparingTo("160");
    }

    @Test
    void voidedInvoiceCanBeInvoicedAgain() {
        var o = order("sales-orders", partner("customers", null), List.of(line(stocked("5", "10"), "3", "33.33")));
        post("/api/sales-orders/" + o.id() + "/confirm", null).expect(200);
        post("/api/sales-orders/" + o.id() + "/ship", fulfil(o, "3")).expect(200);
        long invoice = invoice("sales-orders", o.id());
        assertThat(post("/api/invoices/" + invoice + "/void", null).expect(200).text("status")).isEqualTo("VOID");
        pay(invoice, "1").rejected("is void");
        long again = invoice("sales-orders", o.id());
        assertThat(get("/api/invoices/" + again).number("subtotal")).isEqualByComparingTo("99.99");
    }

    @Test
    void stockCannotGoNegative() {
        var o = order("sales-orders", partner("customers", null), List.of(line(stocked("2", "10"), "3", "20")));
        post("/api/sales-orders/" + o.id() + "/confirm", null).expect(200);
        post("/api/sales-orders/" + o.id() + "/ship", fulfil(o, "3")).rejected("Not enough stock");
        assertThat(get("/api/sales-orders/" + o.id()).text("status")).isEqualTo("CONFIRMED");
    }

    @Test
    void creditLimitCountsOpenOrdersAndInvoices() {
        long customer = partner("customers", 1000), goods = stocked("100", "1");
        var first = order("sales-orders", customer, List.of(line(goods, "5", "100"))); // 600 with tax
        post("/api/sales-orders/" + first.id() + "/confirm", null).expect(200);
        var second = order("sales-orders", customer, List.of(line(goods, "4", "100"))); // 480
        post("/api/sales-orders/" + second.id() + "/confirm", null).rejected("Credit limit exceeded");
        post("/api/sales-orders/" + first.id() + "/ship", fulfil(first, "5")).expect(200);
        long invoice = invoice("sales-orders", first.id());
        post("/api/sales-orders/" + second.id() + "/confirm", null).rejected("Credit limit exceeded");
        pay(invoice, "600").expect(201);
        post("/api/sales-orders/" + second.id() + "/confirm", null).expect(200);
    }

    @Test
    void partialReceiptsAndBillsAddUpToTheCent() {
        long goods = product("GOODS");
        // 7 x 0.335 = 2.345: rounding each receipt on its own would give 0.34 x 7 = 2.38
        var o = order("purchase-orders", partner("suppliers", null), List.of(line(goods, "7", "0.335")));
        String url = "/api/purchase-orders/" + o.id();
        post(url + "/confirm", null).expect(200);
        for (int i = 0; i < 7; i++) {
            post(url + "/receive", fulfil(o, "1")).expect(200);
            if (i % 2 == 1) invoice("purchase-orders", o.id());
        }
        invoice("purchase-orders", o.id());
        assertThat(sum("select sum(subtotal) from invoice where purchase_order_id = ?", o.id())).isEqualByComparingTo("2.35");
        assertThat(sum("select stock_value from product where id = ?", goods)).isEqualByComparingTo("2.35");
    }

    @Test
    void averageCostFollowsReceipts() {
        long goods = stocked("10", "10");
        var o = order("purchase-orders", partner("suppliers", null), List.of(line(goods, "30", "20")));
        post("/api/purchase-orders/" + o.id() + "/confirm", null).expect(200);
        post("/api/purchase-orders/" + o.id() + "/receive", fulfil(o, "30")).expect(200);
        assertThat(sum("select stock_value / on_hand from product where id = ?", goods)).isEqualByComparingTo("17.5");
    }

    @Test
    void transferKeepsTotalStock() {
        long goods = stocked("10", "3");
        long other = post("/api/warehouses", Map.of("code", unique("W"), "name", "Other", "active", true)).id();
        Map<String, Object> in = Map.of("productId", goods, "fromWarehouseId", warehouse, "toWarehouseId", other, "date", TODAY, "quantity", 4);
        post("/api/inventory/transfers", in).expect(204);
        assertThat(sum("select quantity from stock_level where product_id = ? and warehouse_id = ?", goods, other)).isEqualByComparingTo("4");
        assertThat(sum("select on_hand from product where id = ?", goods)).isEqualByComparingTo("10");
        post("/api/inventory/transfers", Map.of("productId", goods, "fromWarehouseId", other, "toWarehouseId", warehouse, "date", TODAY, "quantity", 5))
                .rejected("Not enough stock");
    }

    @Test
    void parallelShipmentsNeverOversell() throws Exception {
        long goods = stocked("5", "10"), customer = partner("customers", null);
        List<Reply> orders = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            var o = order("sales-orders", customer, List.of(line(goods, "1", "20")));
            post("/api/sales-orders/" + o.id() + "/confirm", null).expect(200);
            orders.add(o);
        }
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (Reply o : orders) {
                results.add(pool.submit(() -> post("/api/sales-orders/" + o.id() + "/ship", fulfil(o, "1")).status()));
            }
            int shipped = 0;
            for (var r : results) {
                assertThat(r.get()).isIn(200, 422);
                if (r.get() == 200) shipped++;
            }
            assertThat(shipped).isEqualTo(5);
        }
        assertThat(sum("select on_hand from product where id = ?", goods)).isEqualByComparingTo("0");
    }
}
