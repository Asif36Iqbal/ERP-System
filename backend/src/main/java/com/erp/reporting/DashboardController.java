package com.erp.reporting;

import com.erp.security.CurrentUser;
import com.erp.security.Permission;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Key figures for the home page. Sections the user has no permission for are null. */
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {
    private final JdbcClient jdbc;

    public record Month(LocalDate month, BigDecimal income, BigDecimal expenses) {
    }

    public record Finance(BigDecimal cash, BigDecimal receivable, BigDecimal receivableOverdue, BigDecimal payable,
                          BigDecimal payableOverdue, List<Month> months) {
    }

    public record TopProduct(String name, BigDecimal amount) {
    }

    public record Sales(BigDecimal invoicedThisMonth, BigDecimal invoicedLastMonth, long openOrders, long draftOrders,
                        List<TopProduct> topProducts) {
    }

    public record Purchasing(long openOrders, long awaitingApproval) {
    }

    public record LowStock(Long id, String sku, String name, String unit, BigDecimal onHand, BigDecimal reorderLevel) {
    }

    public record Inventory(BigDecimal value, long lowStockCount, List<LowStock> lowStock) {
    }

    public record Hr(long employees, long pendingLeave, long onLeaveToday) {
    }

    public record Crm(long openLeads, BigDecimal pipelineValue) {
    }

    public record Dashboard(Finance finance, Sales sales, Purchasing purchasing, Inventory inventory, Hr hr, Crm crm) {
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Dashboard dashboard() {
        return new Dashboard(
                CurrentUser.has(Permission.FINANCE_READ) ? finance() : null,
                CurrentUser.has(Permission.SALES_READ) ? sales() : null,
                CurrentUser.has(Permission.PURCHASE_READ) ? purchasing() : null,
                CurrentUser.has(Permission.INVENTORY_READ) ? inventory() : null,
                CurrentUser.has(Permission.HR_READ) ? hr() : null,
                CurrentUser.has(Permission.CRM_READ) ? crm() : null);
    }

    private Finance finance() {
        BigDecimal cash = amount("select sum(l.debit - l.credit) from journal_line l join account a on a.id = l.account_id where a.cash");
        String open = "select sum(total - amount_paid) from invoice where status <> 'VOID' and kind = ";
        List<Month> months = jdbc.sql("""
                select cast(m as date) as month,
                  coalesce(sum(case when a.type = 'INCOME' then l.credit - l.debit end), 0) income,
                  coalesce(sum(case when a.type = 'EXPENSE' then l.debit - l.credit end), 0) expenses
                from generate_series(date_trunc('month', current_date) - interval '5 months', date_trunc('month', current_date), interval '1 month') m
                left join journal_entry e on e.entry_date >= m and e.entry_date < m + interval '1 month'
                left join journal_line l on l.entry_id = e.id left join account a on a.id = l.account_id
                group by m order by m""").query(Month.class).list();
        return new Finance(cash, amount(open + "'CUSTOMER'"), amount(open + "'CUSTOMER' and due_date < current_date"),
                amount(open + "'SUPPLIER'"), amount(open + "'SUPPLIER' and due_date < current_date"), months);
    }

    private Sales sales() {
        String invoiced = "select sum(subtotal) from invoice where kind = 'CUSTOMER' and status <> 'VOID' and date_trunc('month', invoice_date) = date_trunc('month', current_date)";
        List<TopProduct> top = jdbc.sql("""
                select p.name, sum(l.net) amount from invoice_line l join invoice i on i.id = l.invoice_id
                join sales_order_line o on o.id = l.order_line_id join product p on p.id = o.product_id
                where i.kind = 'CUSTOMER' and i.status <> 'VOID' and i.invoice_date > current_date - 90
                group by p.id order by amount desc, p.id limit 5""").query(TopProduct.class).list();
        return new Sales(amount(invoiced), amount(invoiced + " - interval '1 month'"),
                count("sales_order where status in ('CONFIRMED', 'PARTIALLY_FULFILLED')"), count("sales_order where status = 'DRAFT'"), top);
    }

    private Purchasing purchasing() {
        return new Purchasing(count("purchase_order where status in ('CONFIRMED', 'PARTIALLY_FULFILLED')"),
                count("purchase_order where status = 'DRAFT'"));
    }

    private Inventory inventory() {
        String low = "product where active and type = 'GOODS' and on_hand <= reorder_level";
        return new Inventory(amount("select sum(stock_value) from product"), count(low),
                jdbc.sql("select id, sku, name, unit, on_hand, reorder_level from " + low
                        + " order by on_hand / nullif(reorder_level, 0) nulls first, name limit 6").query(LowStock.class).list());
    }

    private Hr hr() {
        return new Hr(count("employee where hire_date <= current_date and (termination_date is null or termination_date >= current_date)"),
                count("leave_request where status = 'PENDING'"),
                count("leave_request where status = 'APPROVED' and current_date between start_date and end_date"));
    }

    private Crm crm() {
        String open = "lead where stage not in ('WON', 'LOST')";
        return new Crm(count(open), amount("select sum(estimated_value) from " + open));
    }

    private BigDecimal amount(String sql) {
        return jdbc.sql("select coalesce((" + sql + "), 0)").query(BigDecimal.class).single();
    }

    private long count(String from) {
        return jdbc.sql("select count(*) from " + from).query(Long.class).single();
    }
}
