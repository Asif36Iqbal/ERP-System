package com.erp.trade;

import com.erp.common.*;
import com.erp.trade.OrderDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {
    private final PurchaseOrderService service;

    @GetMapping
    @PreAuthorize("hasAuthority('PURCHASE_READ')")
    PageResult<OrderRow> list(PageQuery query, @RequestParam(required = false) OrderStatus status,
                              @RequestParam(required = false) Long partnerId) {
        return service.search(query, status, partnerId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PURCHASE_READ')")
    OrderView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PURCHASE_WRITE')")
    OrderView create(@Valid @RequestBody OrderInput in) {
        return service.create(in);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PURCHASE_WRITE')")
    OrderView update(@PathVariable Long id, @Valid @RequestBody OrderInput in) {
        return service.update(id, in);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('PURCHASE_APPROVE')")
    OrderView confirm(@PathVariable Long id) {
        return service.confirm(id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('PURCHASE_WRITE')")
    OrderView cancel(@PathVariable Long id) {
        return service.cancel(id);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('PURCHASE_WRITE')")
    OrderView close(@PathVariable Long id) {
        return service.close(id);
    }

    @PostMapping("/{id}/receive")
    @PreAuthorize("hasAnyAuthority('PURCHASE_WRITE','INVENTORY_WRITE')")
    OrderView receive(@PathVariable Long id, @Valid @RequestBody FulfilInput in) {
        return service.fulfil(id, in);
    }

    @PostMapping("/{id}/invoice")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('PURCHASE_WRITE','FINANCE_WRITE')")
    Map<String, Long> invoice(@PathVariable Long id, @Valid @RequestBody InvoiceInput in) {
        return Map.of("id", service.invoice(id, in));
    }
}
