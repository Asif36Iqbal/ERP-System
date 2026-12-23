package com.erp.manufacturing;

import com.erp.common.*;
import com.erp.manufacturing.ManufacturingService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ManufacturingController {
    private final ManufacturingService service;

    @GetMapping("/boms")
    @PreAuthorize("hasAuthority('MANUFACTURING_READ')")
    PageResult<BomView> boms(PageQuery query) {
        return service.searchBoms(query);
    }

    @PostMapping("/boms")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MANUFACTURING_WRITE')")
    BomView createBom(@Valid @RequestBody BomInput in) {
        return service.saveBom(null, in);
    }

    @PutMapping("/boms/{id}")
    @PreAuthorize("hasAuthority('MANUFACTURING_WRITE')")
    BomView updateBom(@PathVariable Long id, @Valid @RequestBody BomInput in) {
        return service.saveBom(id, in);
    }

    @DeleteMapping("/boms/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('MANUFACTURING_WRITE')")
    void deleteBom(@PathVariable Long id) {
        service.deleteBom(id);
    }

    @GetMapping("/work-orders")
    @PreAuthorize("hasAuthority('MANUFACTURING_READ')")
    PageResult<WorkOrderView> workOrders(PageQuery query, @RequestParam(required = false) WorkOrderStatus status) {
        return service.searchWorkOrders(query, status);
    }

    @GetMapping("/work-orders/{id}")
    @PreAuthorize("hasAuthority('MANUFACTURING_READ')")
    WorkOrderView workOrder(@PathVariable Long id) {
        return service.getWorkOrder(id);
    }

    @PostMapping("/work-orders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MANUFACTURING_WRITE')")
    WorkOrderView createWorkOrder(@Valid @RequestBody WorkOrderInput in) {
        return service.createWorkOrder(in);
    }

    @PostMapping("/work-orders/{id}/start")
    @PreAuthorize("hasAuthority('MANUFACTURING_WRITE')")
    WorkOrderView start(@PathVariable Long id, @Valid @RequestBody DateInput in) {
        return service.start(id, in.date());
    }

    @PostMapping("/work-orders/{id}/complete")
    @PreAuthorize("hasAuthority('MANUFACTURING_WRITE')")
    WorkOrderView complete(@PathVariable Long id, @Valid @RequestBody CompleteInput in) {
        return service.complete(id, in);
    }

    @PostMapping("/work-orders/{id}/cancel")
    @PreAuthorize("hasAuthority('MANUFACTURING_WRITE')")
    WorkOrderView cancel(@PathVariable Long id) {
        return service.cancel(id);
    }
}
