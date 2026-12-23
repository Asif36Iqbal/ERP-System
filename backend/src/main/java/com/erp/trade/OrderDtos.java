package com.erp.trade;

import com.erp.billing.InvoiceStatus;
import com.erp.inventory.ProductType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class OrderDtos {
    private OrderDtos() {
    }

    public record LineInput(@NotNull Long productId, @Size(max = 255) String description,
                            @NotNull @Positive @Digits(integer = 13, fraction = 3) BigDecimal quantity,
                            @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 4) BigDecimal unitPrice,
                            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal discountPct,
                            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal taxRate) {
    }

    public record OrderInput(@NotNull Long partnerId, @NotNull Long warehouseId, @NotNull LocalDate orderDate,
                             LocalDate expectedDate, @Size(max = 1000) String notes,
                             @NotEmpty @Size(max = 200) List<@Valid LineInput> lines) {
    }

    public record FulfilLine(@NotNull Long lineId, @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 3) BigDecimal quantity) {
    }

    public record FulfilInput(@NotNull LocalDate date, @NotEmpty List<@Valid FulfilLine> lines) {
    }

    /** @param reference the supplier's own invoice number, for bills */
    public record InvoiceInput(@NotNull LocalDate date, @Size(max = 60) String reference) {
    }

    public record OrderRow(Long id, String number, Long partnerId, String partnerName, LocalDate orderDate,
                           LocalDate expectedDate, OrderStatus status, BigDecimal total) {
        static OrderRow of(TradeOrder<?> o) {
            return new OrderRow(o.getId(), o.getNumber(), o.getPartner().getId(), o.getPartner().getName(), o.getOrderDate(),
                    o.getExpectedDate(), o.getStatus(), o.getTotal());
        }
    }

    public record LineView(Long id, Long productId, String sku, String productName, ProductType productType, String unit,
                           String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPct,
                           BigDecimal taxRate, BigDecimal net, BigDecimal fulfilledQty, BigDecimal invoicedQty) {
        static LineView of(OrderLine l) {
            var p = l.getProduct();
            return new LineView(l.getId(), p.getId(), p.getSku(), p.getName(), p.getType(), p.getUnit(), l.getDescription(),
                    l.getQuantity(), l.getUnitPrice(), l.getDiscountPct(), l.getTaxRate(), l.net(), l.getFulfilledQty(),
                    l.getInvoicedQty());
        }
    }

    public record DeliveryLineView(String sku, String productName, BigDecimal quantity) {
    }

    public record DeliveryView(Long id, String number, LocalDate date, String createdBy, List<DeliveryLineView> lines) {
        static DeliveryView of(Delivery d) {
            return new DeliveryView(d.getId(), d.getNumber(), d.getDeliveryDate(), d.getCreatedBy(), d.getLines().stream()
                    .map(l -> new DeliveryLineView(l.getProduct().getSku(), l.getProduct().getName(), l.getQuantity())).toList());
        }
    }

    public record InvoiceRef(Long id, String number, LocalDate date, InvoiceStatus status, BigDecimal total) {
    }

    public record OrderView(Long id, String number, Long partnerId, String partnerName, Long warehouseId, String warehouseName,
                            LocalDate orderDate, LocalDate expectedDate, OrderStatus status, BigDecimal subtotal,
                            BigDecimal tax, BigDecimal total, String notes, boolean canInvoice, List<LineView> lines,
                            List<DeliveryView> deliveries, List<InvoiceRef> invoices) {
    }
}
