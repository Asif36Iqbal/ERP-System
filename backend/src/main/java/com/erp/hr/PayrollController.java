package com.erp.hr;

import com.erp.admin.AuditService;
import com.erp.common.*;
import com.erp.finance.*;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static com.erp.common.BusinessException.check;

/** Monthly payroll: a draft is calculated, posted to the ledger and then paid. */
@RestController
@RequestMapping("/api/payroll")
@RequiredArgsConstructor
@Transactional
public class PayrollController {
    private final EmployeeRepository employees;
    private final LeaveRequestRepository leaves;
    private final Ledger ledger;
    private final Sequences sequences;
    private final AuditService audit;
    private final EntityManager em;
    private final Db db;

    public record RunInput(@NotNull YearMonth period) {
    }

    public record PayInput(@NotNull Long accountId, @NotNull LocalDate date) {
    }

    public record PayslipView(Long id, String employeeCode, String employeeName, String jobTitle, int workingDays, int employedDays,
                              int unpaidDays, BigDecimal basic, BigDecimal allowance, BigDecimal leaveDeduction,
                              BigDecimal gross, BigDecimal tax, BigDecimal net) {
    }

    public record RunView(Long id, String number, LocalDate periodStart, PayrollRun.Status status, BigDecimal gross,
                          BigDecimal tax, BigDecimal net, LocalDate paidOn, List<PayslipView> payslips) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    @Transactional(readOnly = true)
    public List<RunView> list() {
        return em.createQuery("select r from PayrollRun r order by r.periodStart desc", PayrollRun.class).getResultStream()
                .map(r -> view(r, false)).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    @Transactional(readOnly = true)
    public RunView get(@PathVariable Long id) {
        return view(db.get(PayrollRun.class, id), true);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYROLL_WRITE')")
    public RunView create(@Valid @RequestBody RunInput in) {
        LocalDate from = in.period().atDay(1), to = in.period().atEndOfMonth();
        check(em.createQuery("select count(r) from PayrollRun r where r.periodStart = :from", Long.class)
                .setParameter("from", from).getSingleResult() == 0, "There is already a payroll for " + in.period());
        PayrollRun run = new PayrollRun();
        run.setNumber(sequences.next("PR"));
        run.setPeriodStart(from);
        for (Employee e : employees.employedBetween(from, to)) {
            Payslip p = calculate(e, from, to);
            p.setRun(run);
            run.getPayslips().add(p);
            run.setGross(run.getGross().add(p.getGross()));
            run.setTax(run.getTax().add(p.getTax()));
            run.setNet(run.getNet().add(p.getNet()));
        }
        check(!run.getPayslips().isEmpty(), "Nobody was employed in " + in.period());
        em.persist(run);
        em.flush();
        audit.log("CREATE", "Payroll", run.getNumber(), in.period().toString());
        return view(run, true);
    }

    /** Pay is proportional to the working days employed; approved unpaid leave is deducted. */
    private Payslip calculate(Employee e, LocalDate from, LocalDate to) {
        LocalDate start = WorkDays.later(from, e.getHireDate()), end = WorkDays.earlier(to, e.getTerminationDate());
        int workingDays = WorkDays.between(from, to), employedDays = WorkDays.between(start, end);
        int unpaid = leaves.activeBetween(e.getId(), start, end).stream()
                .filter(r -> r.getType() == LeaveRequest.Type.UNPAID && r.getStatus() == LeaveRequest.Status.APPROVED)
                .mapToInt(r -> WorkDays.between(WorkDays.later(start, r.getStartDate()), WorkDays.earlier(end, r.getEndDate()))).sum();
        Payslip p = new Payslip();
        p.setEmployee(e);
        p.setWorkingDays(workingDays);
        p.setEmployedDays(employedDays);
        p.setUnpaidDays(unpaid);
        p.setBasic(Money.prorate(e.getMonthlySalary(), employedDays, workingDays));
        p.setAllowance(Money.prorate(e.getMonthlyAllowance(), employedDays, workingDays));
        p.setLeaveDeduction(unpaid == employedDays ? p.getBasic() : Money.prorate(e.getMonthlySalary(), unpaid, workingDays));
        p.setGross(p.getBasic().add(p.getAllowance()).subtract(p.getLeaveDeduction()));
        p.setTax(Money.percent(p.getGross(), e.getTaxRate()));
        p.setNet(p.getGross().subtract(p.getTax()));
        return p;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PAYROLL_WRITE')")
    public void delete(@PathVariable Long id) {
        PayrollRun run = db.lock(PayrollRun.class, id);
        check(run.getStatus() == PayrollRun.Status.DRAFT, "Only a draft can be deleted");
        db.delete(run);
        audit.log("DELETE", "Payroll", run.getNumber());
    }

    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('PAYROLL_WRITE')")
    public RunView post(@PathVariable Long id) {
        PayrollRun run = db.lock(PayrollRun.class, id);
        check(run.getStatus() == PayrollRun.Status.DRAFT, "This payroll is already posted");
        YearMonth period = YearMonth.from(run.getPeriodStart());
        ledger.post(new Ledger.Draft(period.atEndOfMonth(), "Payroll " + period).source("PAYROLL", run.getId(), run.getNumber())
                .debit(AccountKey.SALARIES, run.getGross())
                .credit(AccountKey.PAYROLL_TAX_PAYABLE, run.getTax())
                .credit(AccountKey.WAGES_PAYABLE, run.getNet()));
        run.setStatus(PayrollRun.Status.POSTED);
        audit.log("POST", "Payroll", run.getNumber());
        return view(run, true);
    }

    @PostMapping("/{id}/pay")
    @PreAuthorize("hasAuthority('PAYROLL_WRITE')")
    public RunView pay(@PathVariable Long id, @Valid @RequestBody PayInput in) {
        PayrollRun run = db.lock(PayrollRun.class, id);
        check(run.getStatus() == PayrollRun.Status.POSTED, "Only a posted payroll can be paid");
        Account account = db.get(Account.class, in.accountId());
        check(account.isCash() && account.isActive(), account.getName() + " is not a cash or bank account");
        ledger.post(new Ledger.Draft(in.date(), "Wages paid for " + YearMonth.from(run.getPeriodStart()))
                .source("PAYROLL", run.getId(), run.getNumber())
                .debit(AccountKey.WAGES_PAYABLE, run.getNet()).credit(account, run.getNet()));
        run.setStatus(PayrollRun.Status.PAID);
        run.setPaidOn(in.date());
        audit.log("PAY", "Payroll", run.getNumber());
        return view(run, true);
    }

    /** Cash and bank accounts, for people who run payroll but have no access to finance. */
    @GetMapping("/accounts")
    @PreAuthorize("hasAuthority('PAYROLL_WRITE')")
    @Transactional(readOnly = true)
    public List<FinanceController.AccountView> accounts() {
        return em.createQuery("select a from Account a where a.cash = true and a.active = true order by a.code", Account.class)
                .getResultStream().map(FinanceController.AccountView::of).toList();
    }

    private static RunView view(PayrollRun r, boolean details) {
        return new RunView(r.getId(), r.getNumber(), r.getPeriodStart(), r.getStatus(), r.getGross(), r.getTax(), r.getNet(),
                r.getPaidOn(), !details ? List.of() : r.getPayslips().stream().map(p -> new PayslipView(p.getId(),
                p.getEmployee().getCode(), p.getEmployee().fullName(), p.getEmployee().getJobTitle(), p.getWorkingDays(),
                p.getEmployedDays(), p.getUnpaidDays(), p.getBasic(), p.getAllowance(), p.getLeaveDeduction(), p.getGross(),
                p.getTax(), p.getNet())).toList());
    }
}
