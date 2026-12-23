package com.erp.trade;

import com.erp.billing.*;
import com.erp.common.*;
import com.erp.finance.AccountKey;
import com.erp.finance.Ledger;
import com.erp.inventory.StockService;
import com.erp.partner.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static com.erp.common.BusinessException.check;

@Service
@Transactional
public class SalesOrderService extends OrderService<SalesOrder, SalesOrderLine> {
    private final SalesOrderRepository orders;
    private final JdbcClient jdbc;

    public SalesOrderService(SalesOrderRepository orders, JdbcClient jdbc) {
        super(SalesOrder.class, "Sales order", "SO", "SHP", "salesOrder");
        this.orders = orders;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public PageResult<OrderDtos.OrderRow> search(PageQuery query, OrderStatus status, Long partnerId) {
        return PageResult.of(orders.search(query.like(), status, partnerId, query.newestFirst()), OrderDtos.OrderRow::of);
    }

    @Override
    protected SalesOrder newOrder() {
        return new SalesOrder();
    }

    @Override
    protected SalesOrderLine newLine(SalesOrder order) {
        SalesOrderLine l = new SalesOrderLine();
        l.setOrder(order);
        return l;
    }

    @Override
    protected Partner findPartner(Long id) {
        return db.get(Customer.class, id);
    }

    @Override
    protected void setPartner(SalesOrder order, Partner partner) {
        order.setCustomer((Customer) partner);
    }

    /** Unpaid invoices plus orders that are confirmed but not invoiced may not exceed the credit limit. */
    @Override
    protected void beforeConfirm(SalesOrder o) {
        Customer c = db.lock(Customer.class, o.getCustomer().getId());
        if (c.getCreditLimit() == null) return;
        BigDecimal exposure = jdbc.sql("""
                select coalesce((select sum(total - amount_paid) from invoice where customer_id = :id and status <> 'VOID'), 0)
                     + coalesce((select sum(((case when o.status = 'CLOSED' then l.fulfilled_qty else l.quantity end)
                                   * l.unit_price * (1 - l.discount_pct / 100) - l.invoiced_net) * (1 + l.tax_rate / 100))
                         from sales_order o join sales_order_line l on l.order_id = o.id
                         where o.customer_id = :id and o.status not in ('DRAFT', 'CANCELLED')), 0)""")
                .param("id", c.getId()).query(BigDecimal.class).single();
        BigDecimal after = Money.round(exposure).add(o.getTotal());
        check(after.compareTo(c.getCreditLimit()) <= 0, "Credit limit exceeded for %s: this order would bring the open amount to %s, the limit is %s"
                .formatted(c.getName(), after, c.getCreditLimit()));
    }

    @Override
    protected void link(Delivery delivery, SalesOrder order) {
        delivery.setSalesOrder(order);
    }

    @Override
    protected BigDecimal deliverLine(SalesOrder o, SalesOrderLine l, BigDecimal quantity, StockService.Ref ref, Ledger.Draft draft) {
        if (!l.getProduct().isGoods()) return Money.ZERO;
        BigDecimal cost = stock.issue(l.getProduct().getId(), o.getWarehouse(), quantity, ref);
        draft.debit(AccountKey.COST_OF_GOODS_SOLD, cost).credit(AccountKey.INVENTORY, cost);
        return cost;
    }

    @Override
    protected Invoice createInvoice(SalesOrder order, OrderDtos.InvoiceInput in) {
        return invoices.fromOrder(order, in.date(), in.reference());
    }
}
