package com.erp.trade;

import com.erp.billing.Invoice;
import com.erp.common.*;
import com.erp.finance.AccountKey;
import com.erp.finance.Ledger;
import com.erp.inventory.StockService;
import com.erp.partner.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
@Transactional
public class PurchaseOrderService extends OrderService<PurchaseOrder, PurchaseOrderLine> {
    private final PurchaseOrderRepository orders;

    public PurchaseOrderService(PurchaseOrderRepository orders) {
        super(PurchaseOrder.class, "Purchase order", "PO", "GRN", "purchaseOrder");
        this.orders = orders;
    }

    @Transactional(readOnly = true)
    public PageResult<OrderDtos.OrderRow> search(PageQuery query, OrderStatus status, Long partnerId) {
        return PageResult.of(orders.search(query.like(), status, partnerId, query.newestFirst()), OrderDtos.OrderRow::of);
    }

    @Override
    protected PurchaseOrder newOrder() {
        return new PurchaseOrder();
    }

    @Override
    protected PurchaseOrderLine newLine(PurchaseOrder order) {
        PurchaseOrderLine l = new PurchaseOrderLine();
        l.setOrder(order);
        return l;
    }

    @Override
    protected Partner findPartner(Long id) {
        return db.get(Supplier.class, id);
    }

    @Override
    protected void setPartner(PurchaseOrder order, Partner partner) {
        order.setSupplier((Supplier) partner);
    }

    /** Approval is a permission of its own (PURCHASE_APPROVE); there is no further rule. */
    @Override
    protected void beforeConfirm(PurchaseOrder order) {
    }

    @Override
    protected void link(Delivery delivery, PurchaseOrder order) {
        delivery.setPurchaseOrder(order);
    }

    @Override
    protected BigDecimal deliverLine(PurchaseOrder o, PurchaseOrderLine l, BigDecimal quantity, StockService.Ref ref, Ledger.Draft draft) {
        // The difference of two running totals, so that partial receipts add up to the line total exactly.
        BigDecimal value = l.net(l.getFulfilledQty().add(quantity)).subtract(l.net(l.getFulfilledQty()));
        if (l.getProduct().isGoods()) {
            stock.receive(l.getProduct().getId(), o.getWarehouse(), quantity, value, ref);
            draft.debit(AccountKey.INVENTORY, value);
        } else {
            draft.debit(AccountKey.PURCHASED_SERVICES, value);
        }
        draft.credit(AccountKey.GOODS_RECEIVED_NOT_INVOICED, value);
        return value;
    }

    @Override
    protected Invoice createInvoice(PurchaseOrder order, OrderDtos.InvoiceInput in) {
        return invoices.fromOrder(order, in.date(), in.reference());
    }
}
