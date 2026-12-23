package com.erp.inventory;

import com.erp.admin.AuditService;
import com.erp.common.*;
import com.erp.finance.AccountKey;
import com.erp.finance.Ledger;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.erp.common.BusinessException.check;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Transactional
public class InventoryController {
    private final ProductRepository products;
    private final StockService stock;
    private final Ledger ledger;
    private final Sequences sequences;
    private final AuditService audit;
    private final EntityManager em;
    private final JdbcClient jdbc;
    private final Db db;

    public record NameInput(@NotBlank @Size(max = 80) String name) {
    }

    public record CategoryView(Long id, String name) {
    }

    public record WarehouseInput(@NotBlank @Size(max = 20) String code, @NotBlank @Size(max = 120) String name,
                                 @Size(max = 500) String address, boolean active) {
    }

    public record WarehouseView(Long id, String code, String name, String address, boolean active) {
        static WarehouseView of(Warehouse w) {
            return new WarehouseView(w.getId(), w.getCode(), w.getName(), w.getAddress(), w.isActive());
        }
    }

    public record ProductInput(@NotBlank @Size(max = 40) String sku, @NotBlank @Size(max = 160) String name,
                               @Size(max = 1000) String description, Long categoryId, @NotNull ProductType type,
                               @NotBlank @Size(max = 20) String unit,
                               @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 4) BigDecimal salePrice,
                               @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 4) BigDecimal purchasePrice,
                               @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal taxRate,
                               @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 3) BigDecimal reorderLevel,
                               boolean active) {
    }

    public record ProductView(Long id, String sku, String name, String description, Long categoryId, String categoryName,
                              ProductType type, String unit, BigDecimal salePrice, BigDecimal purchasePrice,
                              BigDecimal taxRate, BigDecimal reorderLevel, boolean active, BigDecimal onHand,
                              BigDecimal averageCost) {
        static ProductView of(Product p) {
            Category c = p.getCategory();
            return new ProductView(p.getId(), p.getSku(), p.getName(), p.getDescription(), c == null ? null : c.getId(),
                    c == null ? null : c.getName(), p.getType(), p.getUnit(), p.getSalePrice(), p.getPurchasePrice(),
                    p.getTaxRate(), p.getReorderLevel(), p.isActive(), p.getOnHand(), p.averageCost());
        }
    }

    public record StockRow(Long productId, String sku, String name, String unit, BigDecimal onHand, BigDecimal committed,
                           BigDecimal onOrder, BigDecimal reorderLevel, BigDecimal averageCost, BigDecimal value, boolean low) {
    }

    public record MovementRow(Long id, Instant createdAt, LocalDate movementDate, String sku, String product, String warehouse,
                              MovementType type, BigDecimal quantity, BigDecimal value, String reference, String note,
                              String createdBy) {
    }

    /** Positive quantities add stock, negative ones remove it. */
    public record AdjustmentInput(@NotNull Long productId, @NotNull Long warehouseId, @NotNull LocalDate date,
                                  @NotNull @Digits(integer = 13, fraction = 3) BigDecimal quantity,
                                  @PositiveOrZero @Digits(integer = 13, fraction = 4) BigDecimal unitCost, boolean opening,
                                  @NotBlank @Size(max = 255) String note) {
    }

    public record TransferInput(@NotNull Long productId, @NotNull Long fromWarehouseId, @NotNull Long toWarehouseId,
                                @NotNull LocalDate date, @NotNull @Positive @Digits(integer = 13, fraction = 3) BigDecimal quantity,
                                @Size(max = 255) String note) {
    }

    // Names and prices of products and warehouses are needed by every department, so reading them only takes a login.

    @GetMapping("/categories")
    @Transactional(readOnly = true)
    public List<CategoryView> categories() {
        return em.createQuery("select c from Category c order by c.name", Category.class).getResultStream()
                .map(c -> new CategoryView(c.getId(), c.getName())).toList();
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public CategoryView createCategory(@Valid @RequestBody NameInput in) {
        return saveCategory(new Category(), in);
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public CategoryView updateCategory(@PathVariable Long id, @Valid @RequestBody NameInput in) {
        return saveCategory(db.get(Category.class, id), in);
    }

    private CategoryView saveCategory(Category c, NameInput in) {
        c.setName(in.name());
        em.persist(c);
        em.flush();
        audit.log("SAVE", "Category", c.getName());
        return new CategoryView(c.getId(), c.getName());
    }

    @DeleteMapping("/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public void deleteCategory(@PathVariable Long id) {
        Category c = db.get(Category.class, id);
        db.delete(c);
        audit.log("DELETE", "Category", c.getName());
    }

    @GetMapping("/warehouses")
    @Transactional(readOnly = true)
    public List<WarehouseView> warehouses() {
        return em.createQuery("select w from Warehouse w order by w.code", Warehouse.class).getResultStream()
                .map(WarehouseView::of).toList();
    }

    @PostMapping("/warehouses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public WarehouseView createWarehouse(@Valid @RequestBody WarehouseInput in) {
        return saveWarehouse(new Warehouse(), in);
    }

    @PutMapping("/warehouses/{id}")
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public WarehouseView updateWarehouse(@PathVariable Long id, @Valid @RequestBody WarehouseInput in) {
        return saveWarehouse(db.get(Warehouse.class, id), in);
    }

    private WarehouseView saveWarehouse(Warehouse w, WarehouseInput in) {
        w.setCode(in.code());
        w.setName(in.name());
        w.setAddress(in.address());
        w.setActive(in.active());
        em.persist(w);
        em.flush();
        audit.log("SAVE", "Warehouse", w.getCode(), w.getName());
        return WarehouseView.of(w);
    }

    @DeleteMapping("/warehouses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public void deleteWarehouse(@PathVariable Long id) {
        Warehouse w = db.get(Warehouse.class, id);
        db.delete(w);
        audit.log("DELETE", "Warehouse", w.getCode(), w.getName());
    }

    @GetMapping("/products")
    @Transactional(readOnly = true)
    public PageResult<ProductView> products(PageQuery query, @RequestParam(required = false) Boolean active,
                                            @RequestParam(required = false) ProductType type,
                                            @RequestParam(required = false) Long categoryId) {
        return PageResult.of(products.search(query.like(), active, type, categoryId, query.pageable(Sort.by("name", "id"))),
                ProductView::of);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public ProductView createProduct(@Valid @RequestBody ProductInput in) {
        return saveProduct(new Product(), in);
    }

    @PutMapping("/products/{id}")
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public ProductView updateProduct(@PathVariable Long id, @Valid @RequestBody ProductInput in) {
        Product p = db.lock(Product.class, id);
        if (p.getType() != in.type()) {
            boolean used = jdbc.sql("""
                    select exists (select 1 from sales_order_line where product_id = :id)
                        or exists (select 1 from purchase_order_line where product_id = :id)
                        or exists (select 1 from stock_movement where product_id = :id)""")
                    .param("id", id).query(Boolean.class).single();
            check(!used, "The type cannot be changed after the product has been used");
        }
        return saveProduct(p, in);
    }

    private ProductView saveProduct(Product p, ProductInput in) {
        boolean isNew = p.getId() == null;
        p.setSku(in.sku());
        p.setName(in.name());
        p.setDescription(in.description());
        p.setCategory(db.getOptional(Category.class, in.categoryId()));
        p.setType(in.type());
        p.setUnit(in.unit());
        p.setSalePrice(in.salePrice());
        p.setPurchasePrice(in.purchasePrice());
        p.setTaxRate(in.taxRate());
        p.setReorderLevel(in.reorderLevel());
        p.setActive(in.active());
        products.saveAndFlush(p);
        audit.log(isNew ? "CREATE" : "UPDATE", "Product", p.getSku(), p.getName());
        return ProductView.of(p);
    }

    @DeleteMapping("/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public void deleteProduct(@PathVariable Long id) {
        Product p = db.get(Product.class, id);
        db.delete(p);
        audit.log("DELETE", "Product", p.getSku(), p.getName());
    }

    /** Stock per product. "Committed" is confirmed for customers but not shipped, "on order" is still to be received. */
    @GetMapping("/inventory/stock")
    @PreAuthorize("hasAuthority('INVENTORY_READ')")
    @Transactional(readOnly = true)
    public PageResult<StockRow> stock(PageQuery query, @RequestParam(required = false) Long warehouseId,
                                      @RequestParam(defaultValue = "false") boolean lowOnly) {
        Pageable page = query.pageable(Sort.unsorted());
        String base = """
                with s as (
                  select p.id, p.sku, p.name, p.unit, p.reorder_level, p.on_hand total, p.stock_value,
                    coalesce((select sum(l.quantity) from stock_level l where l.product_id = p.id
                              and (cast(:wh as bigint) is null or l.warehouse_id = :wh)), 0) on_hand,
                    coalesce((select sum(l.quantity - l.fulfilled_qty) from sales_order_line l join sales_order o on o.id = l.order_id
                              where l.product_id = p.id and o.status in ('CONFIRMED','PARTIALLY_FULFILLED')
                              and (cast(:wh as bigint) is null or o.warehouse_id = :wh)), 0) committed,
                    coalesce((select sum(l.quantity - l.fulfilled_qty) from purchase_order_line l join purchase_order o on o.id = l.order_id
                              where l.product_id = p.id and o.status in ('CONFIRMED','PARTIALLY_FULFILLED')
                              and (cast(:wh as bigint) is null or o.warehouse_id = :wh)), 0) on_order
                  from product p where p.type = 'GOODS' and (p.active or p.on_hand > 0)
                    and (lower(p.sku) like :q or lower(p.name) like :q))
                """;
        String filter = " from s where (not :low or total <= reorder_level) ";
        var params = new java.util.HashMap<String, Object>();
        params.put("wh", warehouseId);
        params.put("q", query.like());
        params.put("low", lowOnly);
        long total = jdbc.sql(base + "select count(*)" + filter).params(params).query(Long.class).single();
        params.put("limit", page.getPageSize());
        params.put("offset", page.getOffset());
        List<StockRow> rows = jdbc.sql(base + """
                        select id product_id, sku, name, unit, on_hand, committed, on_order, reorder_level,
                          case when total = 0 then 0 else round(stock_value / total, 4) end average_cost,
                          case when total = 0 then 0 else round(stock_value * on_hand / total, 2) end as value,
                          total <= reorder_level low""" + filter + "order by name, id limit :limit offset :offset")
                .params(params).query(StockRow.class).list();
        return new PageResult<>(rows, page.getPageNumber(), page.getPageSize(), total);
    }

    @GetMapping("/inventory/movements")
    @PreAuthorize("hasAuthority('INVENTORY_READ')")
    @Transactional(readOnly = true)
    public PageResult<MovementRow> movements(PageQuery query, @RequestParam(required = false) Long productId,
                                             @RequestParam(required = false) Long warehouseId) {
        Pageable page = query.newestFirst();
        String from = """
                 from stock_movement m join product p on p.id = m.product_id join warehouse w on w.id = m.warehouse_id
                where (lower(p.sku) like :q or lower(p.name) like :q or lower(coalesce(m.reference, '')) like :q)
                  and (cast(:product as bigint) is null or m.product_id = :product)
                  and (cast(:wh as bigint) is null or m.warehouse_id = :wh)
                """;
        var params = new java.util.HashMap<String, Object>();
        params.put("q", query.like());
        params.put("product", productId);
        params.put("wh", warehouseId);
        long total = jdbc.sql("select count(*)" + from).params(params).query(Long.class).single();
        params.put("limit", page.getPageSize());
        params.put("offset", page.getOffset());
        List<MovementRow> rows = jdbc.sql("select m.*, p.sku, p.name product, w.name warehouse" + from
                        + " order by m.id desc limit :limit offset :offset").params(params)
                .query((rs, n) -> new MovementRow(rs.getLong("id"), rs.getTimestamp("created_at").toInstant(),
                        rs.getObject("movement_date", LocalDate.class), rs.getString("sku"), rs.getString("product"),
                        rs.getString("warehouse"), MovementType.valueOf(rs.getString("type")), rs.getBigDecimal("quantity"),
                        rs.getBigDecimal("value"), rs.getString("reference"), rs.getString("note"), rs.getString("created_by")))
                .list();
        return new PageResult<>(rows, page.getPageNumber(), page.getPageSize(), total);
    }

    @PostMapping("/inventory/adjustments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public void adjust(@Valid @RequestBody AdjustmentInput in) {
        check(in.quantity().signum() != 0, "The quantity cannot be zero");
        check(!in.opening() || in.quantity().signum() > 0, "Opening stock must be positive");
        Product p = db.get(Product.class, in.productId());
        Warehouse w = db.get(Warehouse.class, in.warehouseId());
        String number = sequences.next("ADJ");
        var ref = new StockService.Ref(in.opening() ? MovementType.OPENING : MovementType.ADJUSTMENT, in.date(), number, in.note());
        AccountKey other = in.opening() ? AccountKey.OPENING_BALANCE : AccountKey.INVENTORY_ADJUSTMENT;
        var draft = new Ledger.Draft(in.date(), "Stock adjustment " + p.getSku() + ": " + in.note()).source("ADJUSTMENT", null, number);
        if (in.quantity().signum() > 0) {
            BigDecimal cost = in.unitCost() != null ? in.unitCost()
                    : p.getOnHand().signum() > 0 ? p.averageCost() : p.getPurchasePrice();
            BigDecimal value = Money.round(in.quantity().multiply(cost));
            stock.receive(p.getId(), w, in.quantity(), value, ref);
            draft.debit(AccountKey.INVENTORY, value).credit(other, value);
        } else {
            BigDecimal value = stock.issue(p.getId(), w, in.quantity().negate(), ref);
            draft.debit(other, value).credit(AccountKey.INVENTORY, value);
        }
        ledger.checkOpen(in.date());
        ledger.post(draft);
        audit.log("ADJUST", "Stock", number, p.getSku() + " " + Money.plain(in.quantity()));
    }

    @PostMapping("/inventory/transfers")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('INVENTORY_WRITE')")
    public void transfer(@Valid @RequestBody TransferInput in) {
        check(!in.fromWarehouseId().equals(in.toWarehouseId()), "Choose two different warehouses");
        Warehouse from = db.get(Warehouse.class, in.fromWarehouseId()), to = db.get(Warehouse.class, in.toWarehouseId());
        String number = sequences.next("TRF");
        stock.transfer(in.productId(), from, to, in.quantity(),
                new StockService.Ref(MovementType.TRANSFER, in.date(), number, in.note()));
        audit.log("TRANSFER", "Stock", number, from.getCode() + " to " + to.getCode());
    }
}
