package com.erp.manufacturing;

import com.erp.admin.AuditService;
import com.erp.common.*;
import com.erp.finance.AccountKey;
import com.erp.finance.Ledger;
import com.erp.inventory.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

import static com.erp.common.BusinessException.check;

@Service
@RequiredArgsConstructor
@Transactional
public class ManufacturingService {
    private final BomRepository boms;
    private final WorkOrderRepository workOrders;
    private final StockService stock;
    private final Ledger ledger;
    private final Sequences sequences;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final Db db;

    public record BomLineInput(@NotNull Long componentId, @NotNull @Positive @Digits(integer = 13, fraction = 3) BigDecimal quantity) {
    }

    public record BomInput(@NotNull Long productId, @NotNull @Positive @Digits(integer = 13, fraction = 3) BigDecimal outputQuantity,
                           @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal overheadCost,
                           @Size(max = 1000) String notes, @NotEmpty @Size(max = 200) List<@Valid BomLineInput> lines) {
    }

    public record WorkOrderInput(@NotNull Long productId, @NotNull Long warehouseId,
                                 @NotNull @Positive @Digits(integer = 13, fraction = 3) BigDecimal quantity,
                                 @NotNull LocalDate plannedStart, LocalDate plannedEnd, @Size(max = 1000) String notes) {
    }

    public record DateInput(@NotNull LocalDate date) {
    }

    public record CompleteInput(@NotNull LocalDate date,
                                @NotNull @Positive @Digits(integer = 13, fraction = 3) BigDecimal producedQty) {
    }

    public record ComponentView(Long productId, String sku, String name, String unit, BigDecimal quantity, BigDecimal available, BigDecimal cost) {
    }

    public record BomView(Long id, Long productId, String sku, String productName, BigDecimal outputQuantity,
                          BigDecimal overheadCost, String notes, BigDecimal unitCost, List<ComponentView> lines) {
    }

    public record WorkOrderView(Long id, String number, Long productId, String productName, String unit, String warehouseName,
                                BigDecimal quantity, BigDecimal producedQty, WorkOrderStatus status, LocalDate plannedStart,
                                LocalDate plannedEnd, LocalDate completedOn, BigDecimal materialCost, BigDecimal overheadCost,
                                String notes, List<ComponentView> components) {
    }

    @Transactional(readOnly = true)
    public PageResult<BomView> searchBoms(PageQuery query) {
        return PageResult.of(boms.search(query.like(), query.newestFirst()), this::view);
    }

    public BomView saveBom(Long id, BomInput in) {
        Bom b = id == null ? new Bom() : db.lock(Bom.class, id);
        Product product = db.get(Product.class, in.productId());
        check(product.isGoods(), "Only goods can be manufactured");
        Set<Long> components = new HashSet<>();
        for (BomLineInput l : in.lines()) {
            check(components.add(l.componentId()), "Each component can be listed only once");
            Product c = db.get(Product.class, l.componentId());
            check(c.isGoods(), c.getName() + " is a service; add its cost as overhead");
            check(!uses(c.getId(), product.getId(), new HashSet<>()), c.getName() + " is itself made from " + product.getName());
        }
        b.setProduct(product);
        b.setOutputQuantity(in.outputQuantity());
        b.setOverheadCost(in.overheadCost());
        b.setNotes(in.notes());
        b.getLines().clear();
        boms.saveAndFlush(b); // removes the old lines before the new ones are inserted
        for (BomLineInput l : in.lines()) {
            b.getLines().add(new BomLine(null, b, db.get(Product.class, l.componentId()), l.quantity()));
        }
        boms.saveAndFlush(b);
        audit.log(id == null ? "CREATE" : "UPDATE", "Bill of materials", product.getSku());
        return view(b);
    }

    /** True when making {@code productId} needs {@code target}, directly or through other bills of materials. */
    private boolean uses(Long productId, Long target, Set<Long> visited) {
        if (productId.equals(target)) return true;
        if (!visited.add(productId)) return false;
        return boms.findByProductId(productId).stream().flatMap(b -> b.getLines().stream())
                .anyMatch(l -> uses(l.getComponent().getId(), target, visited));
    }

    public void deleteBom(Long id) {
        Bom b = db.get(Bom.class, id);
        db.delete(b);
        audit.log("DELETE", "Bill of materials", b.getProduct().getSku());
    }

    @Transactional(readOnly = true)
    public PageResult<WorkOrderView> searchWorkOrders(PageQuery query, WorkOrderStatus status) {
        return PageResult.of(workOrders.search(query.like(), status, query.newestFirst()), this::view);
    }

    @Transactional(readOnly = true)
    public WorkOrderView getWorkOrder(Long id) {
        return view(db.get(WorkOrder.class, id));
    }

    public WorkOrderView createWorkOrder(WorkOrderInput in) {
        Product product = db.get(Product.class, in.productId());
        Bom bom = boms.findByProductId(product.getId())
                .orElseThrow(() -> new BusinessException(product.getName() + " has no bill of materials"));
        check(in.plannedEnd() == null || !in.plannedEnd().isBefore(in.plannedStart()), "The end cannot be before the start");
        Warehouse warehouse = db.get(Warehouse.class, in.warehouseId());
        check(warehouse.isActive(), warehouse.getName() + " is not active");
        WorkOrder w = new WorkOrder();
        w.setNumber(sequences.next("WO"));
        w.setProduct(product);
        w.setWarehouse(warehouse);
        w.setQuantity(in.quantity());
        w.setPlannedStart(in.plannedStart());
        w.setPlannedEnd(in.plannedEnd());
        w.setNotes(in.notes());
        w.setOverheadCost(Money.prorate(bom.getOverheadCost(), in.quantity(), bom.getOutputQuantity()));
        for (BomLine l : bom.getLines()) {
            WorkOrderComponent c = new WorkOrderComponent();
            c.setWorkOrder(w);
            c.setProduct(l.getComponent());
            // Rounded up: a fraction that cannot be measured is still consumed.
            c.setQuantity(l.getQuantity().multiply(in.quantity()).divide(bom.getOutputQuantity(), 3, RoundingMode.UP));
            w.getComponents().add(c);
        }
        workOrders.saveAndFlush(w);
        audit.log("CREATE", "Work order", w.getNumber());
        return view(w);
    }

    /** Issues all components from stock to work in progress. */
    public WorkOrderView start(Long id, LocalDate date) {
        WorkOrder w = db.lock(WorkOrder.class, id);
        check(w.getStatus() == WorkOrderStatus.PLANNED, "Only a planned work order can be started");
        ledger.checkOpen(date);
        var ref = new StockService.Ref(MovementType.PRODUCTION_ISSUE, date, w.getNumber(), null);
        BigDecimal total = Money.ZERO;
        for (WorkOrderComponent c : byProduct(w)) {
            c.setCost(stock.issue(c.getProduct().getId(), w.getWarehouse(), c.getQuantity(), ref));
            total = total.add(c.getCost());
        }
        w.setMaterialCost(total);
        w.setStatus(WorkOrderStatus.IN_PROGRESS);
        ledger.post(new Ledger.Draft(date, "Materials issued to " + w.getNumber()).source("WORK_ORDER", w.getId(), w.getNumber())
                .debit(AccountKey.WORK_IN_PROGRESS, total).credit(AccountKey.INVENTORY, total));
        audit.log("START", "Work order", w.getNumber());
        return view(w);
    }

    /** Puts the finished goods in stock at material plus overhead cost. Scrap makes the good units dearer. */
    public WorkOrderView complete(Long id, CompleteInput in) {
        WorkOrder w = db.lock(WorkOrder.class, id);
        check(w.getStatus() == WorkOrderStatus.IN_PROGRESS, "Only a work order in progress can be completed");
        check(in.producedQty().compareTo(w.getQuantity()) <= 0, "The produced quantity cannot be more than planned");
        ledger.checkOpen(in.date());
        BigDecimal value = w.getMaterialCost().add(w.getOverheadCost());
        stock.receive(w.getProduct().getId(), w.getWarehouse(), in.producedQty(), value,
                new StockService.Ref(MovementType.PRODUCTION_OUTPUT, in.date(), w.getNumber(), null));
        w.setProducedQty(in.producedQty());
        w.setCompletedOn(in.date());
        w.setStatus(WorkOrderStatus.COMPLETED);
        ledger.post(new Ledger.Draft(in.date(), "Production of " + w.getNumber()).source("WORK_ORDER", w.getId(), w.getNumber())
                .debit(AccountKey.INVENTORY, value)
                .credit(AccountKey.WORK_IN_PROGRESS, w.getMaterialCost())
                .credit(AccountKey.OVERHEAD_APPLIED, w.getOverheadCost()));
        audit.log("COMPLETE", "Work order", w.getNumber());
        return view(w);
    }

    /** Cancels the order; components that were already issued go back to stock at the same cost. */
    public WorkOrderView cancel(Long id) {
        WorkOrder w = db.lock(WorkOrder.class, id);
        check(w.getStatus() == WorkOrderStatus.PLANNED || w.getStatus() == WorkOrderStatus.IN_PROGRESS,
                "This work order can no longer be cancelled");
        if (w.getStatus() == WorkOrderStatus.IN_PROGRESS) {
            LocalDate today = LocalDate.now();
            ledger.checkOpen(today);
            var ref = new StockService.Ref(MovementType.PRODUCTION_RETURN, today, w.getNumber(), "Work order cancelled");
            for (WorkOrderComponent c : byProduct(w)) {
                stock.receive(c.getProduct().getId(), w.getWarehouse(), c.getQuantity(), c.getCost(), ref);
            }
            ledger.post(new Ledger.Draft(today, "Materials returned from " + w.getNumber())
                    .source("WORK_ORDER", w.getId(), w.getNumber())
                    .debit(AccountKey.INVENTORY, w.getMaterialCost()).credit(AccountKey.WORK_IN_PROGRESS, w.getMaterialCost()));
        }
        w.setStatus(WorkOrderStatus.CANCELLED);
        audit.log("CANCEL", "Work order", w.getNumber());
        return view(w);
    }

    private static List<WorkOrderComponent> byProduct(WorkOrder w) {
        return w.getComponents().stream().sorted(Comparator.comparing(c -> c.getProduct().getId())).toList();
    }

    private BomView view(Bom b) {
        BigDecimal material = b.getLines().stream().map(l -> l.getQuantity().multiply(cost(l.getComponent())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new BomView(b.getId(), b.getProduct().getId(), b.getProduct().getSku(), b.getProduct().getName(),
                b.getOutputQuantity(), b.getOverheadCost(), b.getNotes(),
                material.add(b.getOverheadCost()).divide(b.getOutputQuantity(), 2, RoundingMode.HALF_UP),
                b.getLines().stream().map(l -> new ComponentView(l.getComponent().getId(), l.getComponent().getSku(),
                        l.getComponent().getName(), l.getComponent().getUnit(), l.getQuantity(), l.getComponent().getOnHand(),
                        Money.round(l.getQuantity().multiply(cost(l.getComponent()))))).toList());
    }

    private static BigDecimal cost(Product p) {
        return p.getOnHand().signum() > 0 ? p.averageCost() : p.getPurchasePrice();
    }

    private WorkOrderView view(WorkOrder w) {
        return new WorkOrderView(w.getId(), w.getNumber(), w.getProduct().getId(), w.getProduct().getName(), w.getProduct().getUnit(),
                w.getWarehouse().getName(), w.getQuantity(), w.getProducedQty(), w.getStatus(), w.getPlannedStart(),
                w.getPlannedEnd(), w.getCompletedOn(), w.getMaterialCost(), w.getOverheadCost(), w.getNotes(),
                w.getComponents().stream().map(c -> new ComponentView(c.getProduct().getId(), c.getProduct().getSku(),
                        c.getProduct().getName(), c.getProduct().getUnit(), c.getQuantity(), available(c, w), c.getCost())).toList());
    }

    private BigDecimal available(WorkOrderComponent c, WorkOrder w) {
        return jdbc.sql("select quantity from stock_level where product_id = ? and warehouse_id = ?")
                .params(c.getProduct().getId(), w.getWarehouse().getId()).query(BigDecimal.class).optional().orElse(BigDecimal.ZERO);
    }
}
