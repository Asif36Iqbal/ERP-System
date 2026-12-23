package com.erp;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityTest extends ApiTest {

    private Reply login(String user, String password) {
        return send(null, HttpMethod.POST, "/api/auth/login", Map.of("username", user, "password", password), null);
    }

    @Test
    void everythingNeedsALogin() {
        for (String url : List.of("/api/products", "/api/dashboard", "/api/users", "/api/invoices?kind=CUSTOMER")) {
            call(null, HttpMethod.GET, url, null).expect(401);
        }
        send("not-a-token", HttpMethod.GET, "/api/products", null, null).expect(401);
    }

    @Test
    void permissionsAreEnforced() {
        String sales = user("SALES_READ", "SALES_WRITE");
        call(sales, HttpMethod.GET, "/api/sales-orders", null).expect(200);
        call(sales, HttpMethod.GET, "/api/invoices?kind=CUSTOMER", null).expect(200);
        call(sales, HttpMethod.GET, "/api/invoices?kind=SUPPLIER", null).expect(403);
        for (String url : List.of("/api/users", "/api/payroll", "/api/hr/employees", "/api/purchase-orders", "/api/payments",
                "/api/reports/trial-balance?asOf=" + TODAY, "/api/finance/journals", "/api/audit")) {
            call(sales, HttpMethod.GET, url, null).expect(403);
        }
        var dashboard = call(sales, HttpMethod.GET, "/api/dashboard", null).expect(200).body();
        assertThat(dashboard.get("finance").isNull()).isTrue();
        assertThat(dashboard.get("sales").isNull()).isFalse();
    }

    @Test
    void buyersCannotApproveTheirOwnOrders() {
        long order = order("purchase-orders", partner("suppliers", null), List.of(line(product("GOODS"), "1", "5"))).id();
        call(user("PURCHASE_READ", "PURCHASE_WRITE"), HttpMethod.POST, "/api/purchase-orders/" + order + "/confirm", null).expect(403);
        call(user("PURCHASE_APPROVE"), HttpMethod.POST, "/api/purchase-orders/" + order + "/confirm", null).expect(200);
    }

    @Test
    void salariesAreHiddenWithoutPayrollPermission() {
        String code = unique("EMP");
        post("/api/hr/employees", Map.of("code", code, "firstName", "Ana", "lastName", "Silva", "jobTitle", "Clerk", "hireDate", TODAY,
                "monthlySalary", 3000, "monthlyAllowance", 0, "taxRate", 10, "annualLeaveDays", 20)).expect(201);
        var seen = call(user("HR_READ"), HttpMethod.GET, "/api/hr/employees?q=" + code, null).expect(200).body().get("content").get(0);
        assertThat(seen.get("monthlySalary").isNull()).isTrue();
    }

    @Test
    void accountIsLockedAfterFiveWrongPasswords() {
        String name = user("CRM_READ");
        for (int i = 0; i < 5; i++) login(name, "wrong-password").expect(401);
        assertThat(login(name, name + "-password").expect(401).text("detail")).contains("Too many failed attempts");
    }

    @Test
    void refreshCookieWorksUntilLogout() {
        String cookie = login("admin", "admin-password").expect(200).cookie();
        send(null, HttpMethod.POST, "/api/auth/refresh", null, cookie).expect(200);
        send(null, HttpMethod.POST, "/api/auth/logout", null, cookie).expect(204);
        send(null, HttpMethod.POST, "/api/auth/refresh", null, cookie).expect(401);
    }

    @Test
    void disabledUsersCannotRefresh() {
        String name = user("CRM_READ");
        String cookie = login(name, name + "-password").expect(200).cookie();
        var u = get("/api/users?q=" + name).body().get("content").get(0);
        put("/api/users/" + u.get("id").asLong(), Map.of("username", name, "fullName", name, "enabled", false,
                "roleIds", List.of(u.get("roles").get(0).get("id").asLong()))).expect(200);
        send(null, HttpMethod.POST, "/api/auth/refresh", null, cookie).expect(401);
        login(name, name + "-password").expect(401);
    }

    @Test
    void lastAdministratorCannotBeRemoved() {
        long adminRole = jdbc.sql("select id from role where name = 'Administrator'").query(Long.class).single();
        put("/api/roles/" + adminRole, Map.of("name", "Administrator", "permissions", List.of("CRM_READ"))).rejected("must keep the ADMIN permission");
    }

    @Test
    void invalidInputNamesTheField() {
        var reply = post("/api/customers", Map.of("name", "", "email", "nope", "paymentTermsDays", 30, "active", true)).expect(400);
        assertThat(reply.body().get("fields").has("name")).isTrue();
        assertThat(reply.body().get("fields").has("email")).isTrue();
        assertThat(post("/api/customers", Map.of("name", "X", "paymentTermsDays", 30)).expect(400).text("detail")).contains("'active'");
    }
}
