package com.erp.inventory;

import com.erp.common.*;
import com.erp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.erp.common.BusinessException.check;

/**
 * The only place that changes stock. Inventory is valued at moving average cost per product.
 * The product keeps a total value rather than an average, so the inventory account always
 * equals the sum of product values to the cent.
 *
 * <p>Every change locks the product row. Callers with several products must go through them
 * in id order, so that two documents never wait for each other.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class StockService {
    private final JdbcClient jdbc;
    private final Db db;

    public record Ref(MovementType type, LocalDate date, String reference, String note) {
    }

    /** Adds stock that has the given total value. */
    public void receive(Long productId, Warehouse warehouse, BigDecimal quantity, BigDecimal value, Ref ref) {
        Product p = lockGoods(productId);
        p.setOnHand(p.getOnHand().add(quantity));
        p.setStockValue(p.getStockValue().add(value));
        move(p, warehouse, quantity, value, ref);
    }

    /** Removes stock at average cost and returns the value that left. */
    public BigDecimal issue(Long productId, Warehouse warehouse, BigDecimal quantity, Ref ref) {
        Product p = lockGoods(productId);
        requireStock(p, warehouse, quantity);
        // The last unit takes the remaining value, so rounding differences never stay behind.
        BigDecimal value = quantity.compareTo(p.getOnHand()) == 0
                ? p.getStockValue()
                : Money.prorate(p.getStockValue(), quantity, p.getOnHand());
        p.setOnHand(p.getOnHand().subtract(quantity));
        p.setStockValue(p.getStockValue().subtract(value));
        move(p, warehouse, quantity.negate(), value.negate(), ref);
        return value;
    }

    public void transfer(Long productId, Warehouse from, Warehouse to, BigDecimal quantity, Ref ref) {
        Product p = lockGoods(productId);
        requireStock(p, from, quantity);
        BigDecimal value = Money.prorate(p.getStockValue(), quantity, p.getOnHand());
        move(p, from, quantity.negate(), value.negate(), ref);
        move(p, to, quantity, value, ref);
    }

    private Product lockGoods(Long productId) {
        Product p = db.lock(Product.class, productId);
        check(p.isGoods(), p.getName() + " is a service and has no stock");
        return p;
    }

    private void requireStock(Product p, Warehouse w, BigDecimal quantity) {
        BigDecimal available = jdbc.sql("select quantity from stock_level where product_id = ? and warehouse_id = ?")
                .params(p.getId(), w.getId()).query(BigDecimal.class).optional().orElse(BigDecimal.ZERO);
        check(available.compareTo(quantity) >= 0, "Not enough stock of %s in %s: %s needed, %s available".formatted(
                p.getName(), w.getName(), Money.plain(quantity), Money.plain(available)));
    }

    private void move(Product p, Warehouse w, BigDecimal quantity, BigDecimal value, Ref ref) {
        // Update first: an upsert would check "quantity >= 0" on the negative insert row before it finds the conflict.
        int updated = jdbc.sql("update stock_level set quantity = quantity + ? where product_id = ? and warehouse_id = ?")
                .params(quantity, p.getId(), w.getId()).update();
        if (updated == 0) {
            jdbc.sql("insert into stock_level (product_id, warehouse_id, quantity) values (?, ?, ?)")
                    .params(p.getId(), w.getId(), quantity).update();
        }
        jdbc.sql("""
                insert into stock_movement (movement_date, product_id, warehouse_id, type, quantity, value, reference, note, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(ref.date(), p.getId(), w.getId(), ref.type().name(), quantity, value, ref.reference(), ref.note(),
                        CurrentUser.name()).update();
    }
}
