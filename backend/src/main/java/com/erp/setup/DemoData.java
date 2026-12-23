package com.erp.setup;

import com.erp.admin.*;
import com.erp.billing.*;
import com.erp.crm.*;
import com.erp.finance.*;
import com.erp.hr.*;
import com.erp.inventory.*;
import com.erp.manufacturing.ManufacturingService;
import com.erp.partner.PartnerController;
import com.erp.security.Permission;
import com.erp.trade.*;
import com.erp.trade.OrderDtos.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Stream;

/** A small furniture company with six months of history, created through the same code that users run. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DemoData {
    static final String PASSWORD = "demo1234";

    private final AdminService admin;
    private final AdminController settings;
    private final PartnerController partners;
    private final InventoryController inventory;
    private final SalesOrderService sales;
    private final PurchaseOrderService purchases;
    private final InvoiceService invoices;
    private final FinanceController finance;
    private final AccountRepository accounts;
    private final ManufacturingService manufacturing;
    private final HrController hr;
    private final PayrollController payroll;
    private final LeadController leads;

    private final LocalDate today = LocalDate.now();
    private final Map<String, Long> products = new HashMap<>();
    private Long bank;

    @Transactional
    public void load() {
        var everything = AuthorityUtils.createAuthorityList(Stream.of(Permission.values()).map(Enum::name).toList());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("demo", null, everything));
        try {
            create();
            log.warn("Demo data loaded. Every demo user has the password '{}'.", PASSWORD);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void create() {
        settings.saveSettings(new AdminController.SettingsInput("Northwind Furniture Ltd", "12 Harbour Road, Bristol", "GB123456789",
                "office@northwind.example", "+44 117 555 0100", "USD", null));
        Map<String, Long> roles = new HashMap<>();
        admin.listRoles().forEach(r -> roles.put(r.name(), r.id()));
        Map.of("sales", "Sales", "buyer", "Purchasing", "manager", "Purchasing manager", "warehouse", "Warehouse",
                "production", "Production", "accountant", "Accountant", "hr", "Human resources").forEach((user, role) ->
                admin.saveUser(null, new AdminService.UserInput(user, role + " user", user + "@northwind.example", true, PASSWORD,
                        Set.of(roles.get(role)))));
        bank = accounts.findBySystemKey(AccountKey.BANK).getId();

        LocalDate start = month(5).withDayOfMonth(1);
        journal(start, "Owner's capital paid in", "1010", "3000", "150000");
        journal(start, "Workshop equipment", "1500", "1010", "30000");

        Long main = inventory.createWarehouse(new InventoryController.WarehouseInput("MAIN", "Main warehouse", "12 Harbour Road, Bristol", true)).id();
        Long north = inventory.createWarehouse(new InventoryController.WarehouseInput("NORTH", "Northern depot", "4 Mill Lane, Leeds", true)).id();
        Long finished = category("Finished goods"), materials = category("Raw materials"), services = category("Services");
        product("DESK-01", "Oak desk", finished, ProductType.GOODS, "pcs", "1250", "210", "10");
        product("CHAIR-01", "Office chair", finished, ProductType.GOODS, "pcs", "340", "92", "20");
        product("SHELF-01", "Wall shelf", finished, ProductType.GOODS, "pcs", "129.50", "28", "30");
        product("LAMP-01", "Desk lamp", finished, ProductType.GOODS, "pcs", "79.90", "17.25", "25");
        product("WOOD-OAK", "Oak board", materials, ProductType.GOODS, "m2", "0", "38", "40");
        product("LEG-STEEL", "Steel desk leg", materials, ProductType.GOODS, "pcs", "0", "9.80", "80");
        product("SCREW-M6", "M6 screw set", materials, ProductType.GOODS, "set", "0", "1.45", "100");
        product("SRV-ASM", "Assembly service", services, ProductType.SERVICE, "hour", "55", "30", "0");

        opening("CHAIR-01", main, "60", start);
        opening("SHELF-01", main, "90", start);
        opening("LAMP-01", main, "70", start);
        opening("DESK-01", main, "25", start);
        inventory.transfer(new InventoryController.TransferInput(products.get("SHELF-01"), main, north, start.plusDays(3), n("20"), "Stock for the depot"));

        Long timber = supplier("Highland Timber", "orders@highland.example", 30);
        Long metal = supplier("Severn Metalworks", "sales@severn.example", 14);
        Long trading = supplier("Comfort Seating Co", "info@comfort.example", 45);
        Long property = supplier("Harbour Properties", "rent@harbour.example", 7);
        Long[] customers = {customer("Brightside Offices", "purchasing@brightside.example", 30, "60000"),
                customer("Cedar Hotel Group", "supplies@cedar.example", 45, "80000"),
                customer("Studio Eleven", "hello@eleven.example", 14, null),
                customer("Lakeside School", "office@lakeside.example", 30, "50000")};

        purchase(timber, main, day(5, 5), true, true, line("WOOD-OAK", "120", "38"));
        purchase(metal, main, day(5, 6), true, true, line("LEG-STEEL", "300", "9.80"), line("SCREW-M6", "250", "1.45"));
        Long deskBom = manufacturing.saveBom(null, new ManufacturingService.BomInput(products.get("DESK-01"), n("1"), n("65"), "Cut, sand, varnish, assemble",
                List.of(new ManufacturingService.BomLineInput(products.get("WOOD-OAK"), n("2.2")),
                        new ManufacturingService.BomLineInput(products.get("LEG-STEEL"), n("4")),
                        new ManufacturingService.BomLineInput(products.get("SCREW-M6"), n("2"))))).productId();
        workOrder(deskBom, main, "30", day(4, 3), true);

        // Sales grow from month to month.
        String[][] plan = {{"6", "10", "12"}, {"8", "9", "14"}, {"9", "14", "10"}, {"10", "15", "18"}, {"12", "18", "16"}};
        for (int i = 0; i < plan.length; i++) {
            int ago = 5 - i;
            if (i == 2) {
                purchase(trading, main, day(ago, 2), true, true, line("CHAIR-01", "80", "94"), line("LAMP-01", "60", "17.50"));
                purchase(timber, main, day(ago, 3), true, true, line("WOOD-OAK", "80", "39.50"));
                workOrder(deskBom, main, "25", day(ago, 8), true);
            }
            sale(customers[i % 4], main, day(ago, 9), i < 4, line("DESK-01", plan[i][0], "1250"), line("CHAIR-01", plan[i][1], "340"));
            sale(customers[(i + 1) % 4], main, day(ago, 18), i < 3, line("SHELF-01", plan[i][2], "129.50"),
                    line("LAMP-01", plan[i][1], "79.90"), line("SRV-ASM", "6", "55"));
            bill(property, day(ago, 1), "6100", "Workshop rent", "2400", true);
            bill(property, day(ago, 20), "6200", "Electricity and water", "380", i < 4);
        }

        // Work that is under way today.
        if (today.getDayOfMonth() > 2) sale(customers[0], main, day(0, 1), false, line("DESK-01", "7", "1250"), line("CHAIR-01", "9", "340"));
        purchase(metal, main, today.minusDays(3), false, false, line("LEG-STEEL", "150", "10.10"));
        Long approved = purchases.create(order(trading, main, today.minusDays(4), line("CHAIR-01", "40", "95"))).id();
        purchases.confirm(approved);
        Long open = sales.create(order(customers[1], main, today.minusDays(2), line("DESK-01", "4", "1250"), line("LAMP-01", "10", "79.90"))).id();
        sales.confirm(open);
        sales.create(order(customers[2], main, today, line("SHELF-01", "12", "129.50")));
        workOrder(deskBom, main, "8", today.plusDays(2), false);

        staff();

        lead("Refit of two floors", "Marlow & Partners", LeadStage.PROPOSAL, "38000", "Referral");
        lead("Reception furniture", "Quayside Clinic", LeadStage.QUALIFIED, "9500", "Website");
        lead("Library shelving", "Ashford College", LeadStage.CONTACTED, "14200", "Trade fair");
        lead("Co-working desks", "Hive Spaces", LeadStage.NEW, "22000", "Website");
        lead("Restaurant tables", "Olive & Thyme", LeadStage.LOST, "7800", "Cold call");
    }

    private void staff() {
        Long workshop = hr.createDepartment(new HrController.NameInput("Workshop")).id();
        Long office = hr.createDepartment(new HrController.NameInput("Office")).id();
        Long commercial = hr.createDepartment(new HrController.NameInput("Sales")).id();
        LocalDate start = month(5).withDayOfMonth(1);
        Long amir = employee("Amir", "Khan", workshop, "Workshop lead", start.minusYears(3), "3600", "150");
        Long elena = employee("Elena", "Rossi", workshop, "Carpenter", start.minusYears(1), "2900", "100");
        Long tom = employee("Tom", "Baker", commercial, "Account manager", start.minusMonths(8), "3300", "200");
        Long grace = employee("Grace", "Okafor", office, "Bookkeeper", month(3).withDayOfMonth(10), "3100", "0");
        LocalDate monday = month(2).withDayOfMonth(8).with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        leave(elena, LeaveRequest.Type.UNPAID, monday, monday.plusDays(1), true);
        leave(tom, LeaveRequest.Type.ANNUAL, monday, monday.plusDays(4), true);
        LocalDate next = today.with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY));
        if (next.getYear() == next.plusDays(2).getYear()) leave(amir, LeaveRequest.Type.ANNUAL, next, next.plusDays(2), false);

        for (int ago = 5; ago >= 1; ago--) {
            YearMonth period = YearMonth.from(month(ago));
            Long run = payroll.create(new PayrollController.RunInput(period)).id();
            payroll.post(run);
            LocalDate payday = period.plusMonths(1).atDay(2);
            if (!payday.isAfter(today)) payroll.pay(run, new PayrollController.PayInput(bank, payday));
        }
        LocalDate workday = today;
        while (workday.getDayOfWeek() == DayOfWeek.SATURDAY || workday.getDayOfWeek() == DayOfWeek.SUNDAY) workday = workday.minusDays(1);
        var in = java.time.LocalTime.of(9, 0);
        hr.saveAttendance(new HrController.AttendanceInput(workday, List.of(
                new HrController.AttendanceEntry(amir, HrController.AttendanceStatus.PRESENT, in, null),
                new HrController.AttendanceEntry(elena, HrController.AttendanceStatus.PRESENT, in, null),
                new HrController.AttendanceEntry(grace, HrController.AttendanceStatus.REMOTE, in, null))));
    }

    private LocalDate month(int ago) {
        return today.withDayOfMonth(1).minusMonths(ago);
    }

    private LocalDate day(int monthsAgo, int day) {
        return month(monthsAgo).withDayOfMonth(day);
    }

    private static BigDecimal n(String s) {
        return new BigDecimal(s);
    }

    private void journal(LocalDate date, String text, String debit, String credit, String amount) {
        finance.createJournal(new FinanceController.JournalInput(date, text, List.of(
                new FinanceController.JournalLineInput(accounts.findByCode(debit).getId(), n(amount), null),
                new FinanceController.JournalLineInput(accounts.findByCode(credit).getId(), null, n(amount)))));
    }

    private Long category(String name) {
        return inventory.createCategory(new InventoryController.NameInput(name)).id();
    }

    private void product(String sku, String name, Long category, ProductType type, String unit, String sale, String cost, String reorder) {
        products.put(sku, inventory.createProduct(new InventoryController.ProductInput(sku, name, null, category, type, unit,
                n(sale), n(cost), n("20"), n(reorder), true)).id());
    }

    private void opening(String sku, Long warehouse, String quantity, LocalDate date) {
        inventory.adjust(new InventoryController.AdjustmentInput(products.get(sku), warehouse, date, n(quantity), null, true, "Opening stock"));
    }

    private Long supplier(String name, String email, int terms) {
        return partners.createSupplier(new PartnerController.PartnerInput(null, name, null, email, null, null, null, terms, null, true)).id();
    }

    private Long customer(String name, String email, int terms, String limit) {
        return partners.createCustomer(new PartnerController.PartnerInput(null, name, null, email, null, null, null, terms,
                limit == null ? null : n(limit), true)).id();
    }

    private LineInput line(String sku, String quantity, String price) {
        return new LineInput(products.get(sku), null, n(quantity), n(price), BigDecimal.ZERO, n("20"));
    }

    private OrderInput order(Long partner, Long warehouse, LocalDate date, LineInput... lines) {
        return new OrderInput(partner, warehouse, date, date.plusDays(7), null, List.of(lines));
    }

    private static FulfilInput all(OrderView order, LocalDate date) {
        return new FulfilInput(date, order.lines().stream().map(l -> new FulfilLine(l.id(), l.quantity())).toList());
    }

    private void purchase(Long supplier, Long warehouse, LocalDate date, boolean receive, boolean pay, LineInput... lines) {
        OrderView o = purchases.create(order(supplier, warehouse, date, lines));
        if (!receive) return;
        purchases.confirm(o.id());
        purchases.fulfil(o.id(), all(o, date.plusDays(2)));
        Long invoice = purchases.invoice(o.id(), new OrderDtos.InvoiceInput(date.plusDays(3), "S-" + o.number()));
        if (pay) pay(invoice, date.plusDays(12));
    }

    private void sale(Long customer, Long warehouse, LocalDate date, boolean pay, LineInput... lines) {
        OrderView o = sales.create(order(customer, warehouse, date, lines));
        sales.confirm(o.id());
        sales.fulfil(o.id(), all(o, date.plusDays(1)));
        Long invoice = sales.invoice(o.id(), new OrderDtos.InvoiceInput(date.plusDays(1), null));
        LocalDate paid = date.plusDays(20);
        if (pay && !paid.isAfter(today)) pay(invoice, paid);
    }

    private void bill(Long supplier, LocalDate date, String account, String text, String amount, boolean pay) {
        Long id = invoices.createManual(new InvoiceService.InvoiceInput(InvoiceKind.SUPPLIER, supplier, date, null, null, null, List.of(
                new InvoiceService.LineInput(accounts.findByCode(account).getId(), text, BigDecimal.ONE, n(amount), BigDecimal.ZERO)))).id();
        if (pay) pay(id, date.plusDays(5));
    }

    private void pay(Long invoice, LocalDate date) {
        LocalDate when = date.isAfter(today) ? today : date;
        invoices.pay(new InvoiceService.PaymentInput(invoice, bank, when, invoices.get(invoice).balance(), PaymentMethod.BANK_TRANSFER, null));
    }

    private void workOrder(Long product, Long warehouse, String quantity, LocalDate date, boolean complete) {
        Long id = manufacturing.createWorkOrder(new ManufacturingService.WorkOrderInput(product, warehouse, n(quantity), date, date.plusDays(4), null)).id();
        if (!complete) return;
        manufacturing.start(id, date);
        manufacturing.complete(id, new ManufacturingService.CompleteInput(date.plusDays(4), n(quantity)));
    }

    private Long employee(String first, String last, Long department, String title, LocalDate hired, String salary, String allowance) {
        return hr.createEmployee(new HrController.EmployeeInput(null, first, last, (first + "@northwind.example").toLowerCase(), null,
                department, title, hired, null, n(salary), n(allowance), n("18"), 25)).id();
    }

    private void leave(Long employee, LeaveRequest.Type type, LocalDate from, LocalDate to, boolean approve) {
        Long id = hr.requestLeave(new HrController.LeaveInput(employee, type, from, to, null)).id();
        if (approve) hr.decideLeave(id, "approve");
    }

    private void lead(String title, String company, LeadStage stage, String value, String source) {
        leads.create(new LeadController.LeadInput(title, company, null, null, null, source, stage, n(value), today.plusDays(30), null, null));
    }
}
