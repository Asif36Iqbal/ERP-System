package com.erp;

import org.junit.jupiter.api.Test;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/** Finance, manufacturing, people and leads. */
class OperationsTest extends ApiTest {

    private Reply journal(Object date, long debit, String debitAmount, long credit, String creditAmount) {
        return post("/api/finance/journals", Map.of("entryDate", date, "description", "test", "lines", List.of(
                Map.of("accountId", debit, "debit", debitAmount), Map.of("accountId", credit, "credit", creditAmount))));
    }

    @Test
    void manualJournals() {
        long bank = account("BANK"), equity = account("OPENING_BALANCE");
        journal(TODAY, bank, "100", equity, "90").rejected("must be equal");
        journal(TODAY, account("ACCOUNTS_RECEIVABLE"), "100", equity, "100").rejected("control account");
        var before = balance("BANK");
        long id = journal(TODAY, bank, "100", equity, "100").expect(201).id();
        post("/api/finance/journals/" + id + "/reverse", null).expect(200);
        post("/api/finance/journals/" + id + "/reverse", null).rejected("already reversed");
        assertThat(balance("BANK")).isEqualByComparingTo(before);
    }

    @Test
    void closedPeriodRejectsEveryPosting() {
        var settings = new HashMap<String, Object>(Map.of("companyName", "Test", "currency", "USD"));
        settings.put("booksClosedThrough", TODAY.minusDays(10));
        put("/api/settings", settings).expect(200);
        try {
            journal(TODAY.minusDays(10), account("BANK"), "1", account("OPENING_BALANCE"), "1").rejected("books are closed");
            post("/api/inventory/adjustments", Map.of("productId", product("GOODS"), "warehouseId", warehouse, "date", TODAY.minusDays(20),
                    "quantity", 1, "unitCost", 1, "opening", false, "note", "late")).rejected("books are closed");
            journal(TODAY.minusDays(9), account("BANK"), "1", account("OPENING_BALANCE"), "1").expect(201);
        } finally {
            settings.put("booksClosedThrough", null);
            put("/api/settings", settings).expect(200);
        }
    }

    @Test
    void reportsBalance() {
        journal(TODAY, account("BANK"), "250.50", account("OPENING_BALANCE"), "250.50").expect(201);
        long supplier = partner("suppliers", null);
        long bill = post("/api/invoices", Map.of("kind", "SUPPLIER", "partnerId", supplier, "invoiceDate", TODAY, "lines", List.of(
                Map.of("accountId", account("PURCHASED_SERVICES"), "description", "Consulting", "quantity", 1, "unitPrice", 200, "taxRate", 10))))
                .expect(201).id();
        pay(bill, "20").expect(201);
        var trial = get("/api/reports/trial-balance?asOf=" + TODAY).expect(200);
        assertThat(trial.number("totalDebit")).isEqualByComparingTo(trial.number("totalCredit"));
        var sheet = get("/api/reports/balance-sheet?asOf=" + TODAY).expect(200);
        assertThat(sheet.number("totalAssets")).isEqualByComparingTo(sheet.number("totalLiabilities").add(sheet.number("totalEquity")));
        assertThat(get("/api/reports/aging?kind=SUPPLIER").expect(200).body().toString()).contains("\"partnerId\":" + supplier);
    }

    @Test
    void productionCostsMaterialsAndOverhead() {
        long wood = stocked("20", "5"), screws = stocked("100", "0.10"), table = product("GOODS");
        Map<String, Object> bom = Map.of("productId", table, "outputQuantity", 2, "overheadCost", 30, "lines",
                List.of(Map.of("componentId", wood, "quantity", 4), Map.of("componentId", screws, "quantity", 16)));
        long bomId = post("/api/boms", bom).expect(201).id();
        put("/api/boms/" + bomId, bom).expect(200);
        post("/api/boms", Map.of("productId", wood, "outputQuantity", 1, "overheadCost", 0, "lines",
                List.of(Map.of("componentId", table, "quantity", 1)))).rejected("is itself made from");

        long order = post("/api/work-orders", Map.of("productId", table, "warehouseId", warehouse, "quantity", 5, "plannedStart", TODAY)).expect(201).id();
        String url = "/api/work-orders/" + order;
        post(url + "/complete", Map.of("date", TODAY, "producedQty", 5)).rejected("in progress");
        // 10 wood at 5 + 40 screws at 0.10 = 54; overhead 30 / 2 * 5 = 75
        assertThat(post(url + "/start", Map.of("date", TODAY)).expect(200).number("materialCost")).isEqualByComparingTo("54");
        post(url + "/complete", Map.of("date", TODAY, "producedQty", 4)).expect(200);
        assertThat(sum("select stock_value from product where id = ?", table)).isEqualByComparingTo("129");
        assertThat(sum("select on_hand from product where id = ?", table)).isEqualByComparingTo("4");

        long cancelled = post("/api/work-orders", Map.of("productId", table, "warehouseId", warehouse, "quantity", 5, "plannedStart", TODAY)).id();
        post("/api/work-orders/" + cancelled + "/start", Map.of("date", TODAY)).expect(200);
        post("/api/work-orders/" + cancelled + "/cancel", null).expect(200);
        assertThat(sum("select stock_value from product where id = ?", wood)).isEqualByComparingTo("50");
    }

    @Test
    void payrollProratesAndDeductsUnpaidLeave() {
        // June 2020 has 22 working days and starts on a Monday.
        long full = employee("2020-01-01", null, "2200"), late = employee("2020-06-16", null, "2200"), gone = employee("2020-01-01", "2020-05-31", "2200");
        long leave = post("/api/hr/leave", Map.of("employeeId", full, "type", "UNPAID", "startDate", "2020-06-04", "endDate", "2020-06-08"))
                .expect(201).id(); // Thursday to Monday: 3 working days
        post("/api/hr/leave/" + leave + "/approve", null).expect(200);

        var run = post("/api/payroll", Map.of("period", "2020-06")).expect(201);
        post("/api/payroll", Map.of("period", "2020-06")).rejected("already a payroll");
        assertThat(sum("select gross from payslip where run_id = ? and employee_id = ?", run.id(), full)).isEqualByComparingTo("1900");
        assertThat(sum("select net from payslip where run_id = ? and employee_id = ?", run.id(), full)).isEqualByComparingTo("1710");
        assertThat(sum("select gross from payslip where run_id = ? and employee_id = ?", run.id(), late)).isEqualByComparingTo("1100");
        assertThat(sum("select count(*) from payslip where run_id = ? and employee_id = ?", run.id(), gone)).isEqualByComparingTo("0");

        post("/api/payroll/" + run.id() + "/pay", Map.of("accountId", account("BANK"), "date", "2020-07-01")).rejected("posted");
        post("/api/payroll/" + run.id() + "/post", null).expect(200);
        post("/api/hr/leave/" + leave + "/cancel", null).rejected("already posted");
        assertThat(post("/api/payroll/" + run.id() + "/pay", Map.of("accountId", account("BANK"), "date", "2020-07-01")).expect(200).text("status"))
                .isEqualTo("PAID");
        assertThat(balance("WAGES_PAYABLE")).isEqualByComparingTo("0");
    }

    private long employee(String hired, String terminated, String salary) {
        Map<String, Object> in = new HashMap<>(Map.of("firstName", "Test", "lastName", unique("Person"), "jobTitle", "Tester", "hireDate", hired,
                "monthlySalary", salary, "monthlyAllowance", 0, "taxRate", 10, "annualLeaveDays", 5));
        in.put("terminationDate", terminated);
        return post("/api/hr/employees", in).expect(201).id();
    }

    @Test
    void annualLeaveIsLimited() {
        long e = employee("2020-01-01", null, "1000");
        LocalDate monday = LocalDate.of(2021, 3, 1).with(TemporalAdjusters.firstInMonth(DayOfWeek.MONDAY));
        long id = post("/api/hr/leave", Map.of("employeeId", e, "type", "ANNUAL", "startDate", monday, "endDate", monday.plusDays(3))).expect(201).id();
        post("/api/hr/leave", Map.of("employeeId", e, "type", "SICK", "startDate", monday, "endDate", monday)).rejected("already has leave");
        post("/api/hr/leave/" + id + "/approve", null).expect(200);
        post("/api/hr/leave", Map.of("employeeId", e, "type", "ANNUAL", "startDate", monday.plusDays(7), "endDate", monday.plusDays(8)))
                .rejected("1 days of annual leave left");
        post("/api/hr/leave/" + id + "/reject", null).rejected("already approved");
    }

    @Test
    void attendanceCanBeCorrected() {
        long e = employee("2020-01-01", null, "1000");
        for (String status : List.of("ABSENT", "PRESENT")) {
            put("/api/hr/attendance", Map.of("date", "2022-05-02", "entries", List.of(Map.of("employeeId", e, "status", status, "checkIn", "09:00")))).expect(204);
        }
        assertThat(jdbc.sql("select status from attendance where employee_id = ?").param(e).query(String.class).list()).containsExactly("PRESENT");
    }

    @Test
    void leadBecomesCustomer() {
        String company = unique("Company");
        long id = post("/api/leads", Map.of("title", "Deal", "company", company, "stage", "NEW", "estimatedValue", 500)).expect(201).id();
        put("/api/leads/" + id + "/stage", Map.of("stage", "PROPOSAL")).expect(200);
        post("/api/leads/" + id + "/activities", Map.of("type", "CALL", "note", "Talked about price")).expect(204);
        assertThat(get("/api/leads/" + id + "/activities").body().size()).isEqualTo(1);
        assertThat(post("/api/leads/" + id + "/convert", null).expect(200).text("stage")).isEqualTo("WON");
        post("/api/leads/" + id + "/convert", null).rejected("already a customer");
        assertThat(get("/api/customers?q=" + company).body().get("total").asInt()).isEqualTo(1);
    }

    @Test
    void searchTreatsWildcardsLiterally() {
        assertThat(get("/api/products?q=%25").expect(200).body().get("total").asInt()).isZero();
    }
}
