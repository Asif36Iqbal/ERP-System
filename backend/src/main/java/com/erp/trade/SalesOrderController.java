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
@RequestMapping("/api/sales-orders")
@RequiredArgsConstructor
public class SalesOrderController {
    private final SalesOrderService service;

    @GetMapping
    @PreAuthorize("hasAuthority('SALES_READ')")
    PageResult<OrderRow> list(PageQuery query, @RequestParam(required = false) OrderStatus status,
                              @RequestParam(required = false) Long partnerId) {
        return service.search(query, status, partnerId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('SALES_READ')")
    OrderView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SALES_WRITE')")
    OrderView create(@Valid @RequestBody OrderInput in) {
        return service.create(in);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('SALES_WRITE')")
    OrderView update(@PathVariable Long id, @Valid @RequestBody OrderInput in) {
        return service.update(id, in);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('SALES_WRITE')")
    OrderView confirm(@PathVariable Long id) {
        return service.confirm(id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('SALES_WRITE')")
    OrderView cancel(@PathVariable Long id) {
        return service.cancel(id);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('SALES_WRITE')")
    OrderView close(@PathVariable Long id) {
        return service.close(id);
    }

    @PostMapping("/{id}/ship")
    @PreAuthorize("hasAnyAuthority('SALES_WRITE','INVENTORY_WRITE')")
    OrderView ship(@PathVariable Long id, @Valid @RequestBody FulfilInput in) {
        return service.fulfil(id, in);
    }

    @PostMapping("/{id}/invoice")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('SALES_WRITE','FINANCE_WRITE')")
    Map<String, Long> invoice(@PathVariable Long id, @Valid @RequestBody InvoiceInput in) {
        return Map.of("id", service.invoice(id, in));
    }
}
