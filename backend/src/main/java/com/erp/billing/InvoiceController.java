package com.erp.billing;

import com.erp.common.*;
import com.erp.security.CurrentUser;
import com.erp.security.Permission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class InvoiceController {
    private final InvoiceService service;

    @GetMapping("/invoices")
    PageResult<InvoiceService.InvoiceRow> list(@RequestParam InvoiceKind kind, PageQuery query,
                                               @RequestParam(required = false) InvoiceStatus status,
                                               @RequestParam(defaultValue = "false") boolean overdue,
                                               @RequestParam(required = false) Long partnerId) {
        requireRead(kind);
        return service.search(kind, query, status, overdue, partnerId);
    }

    @GetMapping("/invoices/{id}")
    InvoiceService.InvoiceView get(@PathVariable Long id) {
        var invoice = service.get(id);
        requireRead(invoice.kind());
        return invoice;
    }

    @PostMapping("/invoices")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('FINANCE_WRITE')")
    InvoiceService.InvoiceView create(@Valid @RequestBody InvoiceService.InvoiceInput in) {
        return service.createManual(in);
    }

    @PostMapping("/invoices/{id}/void")
    @PreAuthorize("hasAuthority('FINANCE_WRITE')")
    InvoiceService.InvoiceView voidInvoice(@PathVariable Long id) {
        return service.voidInvoice(id);
    }

    @GetMapping("/payments")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    PageResult<InvoiceService.PaymentView> payments(PageQuery query, @RequestParam(required = false) InvoiceKind kind) {
        return service.searchPayments(query, kind);
    }

    @PostMapping("/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('FINANCE_WRITE')")
    InvoiceService.PaymentView pay(@Valid @RequestBody InvoiceService.PaymentInput in) {
        return service.pay(in);
    }

    @PostMapping("/payments/{id}/void")
    @PreAuthorize("hasAuthority('FINANCE_WRITE')")
    InvoiceService.PaymentView voidPayment(@PathVariable Long id) {
        return service.voidPayment(id);
    }

    /** Sales sees customer invoices, purchasing sees bills, finance sees both. */
    private static void requireRead(InvoiceKind kind) {
        Permission own = kind == InvoiceKind.CUSTOMER ? Permission.SALES_READ : Permission.PURCHASE_READ;
        if (!CurrentUser.has(own) && !CurrentUser.has(Permission.FINANCE_READ)) throw new AccessDeniedException("");
    }
}
