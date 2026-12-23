package com.erp.hr;

import com.erp.admin.AuditService;
import com.erp.common.*;
import com.erp.security.CurrentUser;
import com.erp.security.Permission;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

import static com.erp.common.BusinessException.check;

@RestController
@RequestMapping("/api/hr")
@RequiredArgsConstructor
@Transactional
public class HrController {
    private final EmployeeRepository employees;
    private final LeaveRequestRepository leaves;
    private final Sequences sequences;
    private final AuditService audit;
    private final EntityManager em;
    private final JdbcClient jdbc;
    private final Db db;

    public enum AttendanceStatus {PRESENT, REMOTE, HALF_DAY, ABSENT, ON_LEAVE}

    public record NameInput(@NotBlank @Size(max = 80) String name) {
    }

    public record DepartmentView(Long id, String name, long employees) {
    }

    public record EmployeeInput(@Size(max = 30) String code, @NotBlank @Size(max = 80) String firstName,
                                @NotBlank @Size(max = 80) String lastName, @Email @Size(max = 160) String email,
                                @Size(max = 60) String phone, Long departmentId, @NotBlank @Size(max = 120) String jobTitle,
                                @NotNull LocalDate hireDate, LocalDate terminationDate,
                                @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal monthlySalary,
                                @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal monthlyAllowance,
                                @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal taxRate,
                                @Min(0) @Max(365) int annualLeaveDays) {
    }

    /** Pay fields are null for people without the payroll permission. */
    public record EmployeeView(Long id, String code, String firstName, String lastName, String fullName, String email, String phone,
                               Long departmentId, String departmentName, String jobTitle, LocalDate hireDate,
                               LocalDate terminationDate, boolean active, BigDecimal monthlySalary, BigDecimal monthlyAllowance,
                               BigDecimal taxRate, int annualLeaveDays) {
        static EmployeeView of(Employee e) {
            boolean pay = CurrentUser.has(Permission.PAYROLL_READ);
            Department d = e.getDepartment();
            return new EmployeeView(e.getId(), e.getCode(), e.getFirstName(), e.getLastName(), e.fullName(), e.getEmail(),
                    e.getPhone(), d == null ? null : d.getId(), d == null ? null : d.getName(), e.getJobTitle(), e.getHireDate(),
                    e.getTerminationDate(), e.employedOn(LocalDate.now()), pay ? e.getMonthlySalary() : null,
                    pay ? e.getMonthlyAllowance() : null, pay ? e.getTaxRate() : null, e.getAnnualLeaveDays());
        }
    }

    public record LeaveInput(@NotNull Long employeeId, @NotNull LeaveRequest.Type type, @NotNull LocalDate startDate,
                             @NotNull LocalDate endDate, @Size(max = 500) String reason) {
    }

    public record LeaveView(Long id, Long employeeId, String employeeName, LeaveRequest.Type type, LocalDate startDate,
                            LocalDate endDate, int days, LeaveRequest.Status status, String reason, String decidedBy) {
        static LeaveView of(LeaveRequest r) {
            return new LeaveView(r.getId(), r.getEmployee().getId(), r.getEmployee().fullName(), r.getType(), r.getStartDate(),
                    r.getEndDate(), r.getDays(), r.getStatus(), r.getReason(), r.getDecidedBy());
        }
    }

    public record AttendanceEntry(@NotNull Long employeeId, @NotNull AttendanceStatus status, LocalTime checkIn, LocalTime checkOut) {
    }

    public record AttendanceInput(@NotNull LocalDate date, @NotEmpty @Size(max = 1000) List<@Valid AttendanceEntry> entries) {
    }

    public record AttendanceRow(Long employeeId, String employeeName, String departmentName, AttendanceStatus status,
                                LocalTime checkIn, LocalTime checkOut, boolean onLeave) {
    }

    @GetMapping("/departments")
    @PreAuthorize("hasAuthority('HR_READ')")
    @Transactional(readOnly = true)
    public List<DepartmentView> departments() {
        return jdbc.sql("""
                select d.id, d.name, count(e.id) employees from department d
                left join employee e on e.department_id = d.id and (e.termination_date is null or e.termination_date >= current_date)
                group by d.id order by d.name""").query(DepartmentView.class).list();
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('HR_WRITE')")
    public DepartmentView createDepartment(@Valid @RequestBody NameInput in) {
        return saveDepartment(new Department(), in);
    }

    @PutMapping("/departments/{id}")
    @PreAuthorize("hasAuthority('HR_WRITE')")
    public DepartmentView updateDepartment(@PathVariable Long id, @Valid @RequestBody NameInput in) {
        return saveDepartment(db.get(Department.class, id), in);
    }

    private DepartmentView saveDepartment(Department d, NameInput in) {
        d.setName(in.name());
        em.persist(d);
        em.flush();
        audit.log("SAVE", "Department", d.getName());
        return new DepartmentView(d.getId(), d.getName(), 0);
    }

    @DeleteMapping("/departments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('HR_WRITE')")
    public void deleteDepartment(@PathVariable Long id) {
        Department d = db.get(Department.class, id);
        db.delete(d);
        audit.log("DELETE", "Department", d.getName());
    }

    @GetMapping("/employees")
    @PreAuthorize("hasAuthority('HR_READ')")
    @Transactional(readOnly = true)
    public PageResult<EmployeeView> employees(PageQuery query, @RequestParam(required = false) Long departmentId,
                                              @RequestParam(required = false) Boolean active) {
        return PageResult.of(employees.search(query.like(), departmentId, active,
                query.pageable(Sort.by("firstName", "lastName", "id"))), EmployeeView::of);
    }

    @PostMapping("/employees")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('HR_WRITE')")
    public EmployeeView createEmployee(@Valid @RequestBody EmployeeInput in) {
        return saveEmployee(new Employee(), in);
    }

    @PutMapping("/employees/{id}")
    @PreAuthorize("hasAuthority('HR_WRITE')")
    public EmployeeView updateEmployee(@PathVariable Long id, @Valid @RequestBody EmployeeInput in) {
        return saveEmployee(db.lock(Employee.class, id), in);
    }

    private EmployeeView saveEmployee(Employee e, EmployeeInput in) {
        boolean isNew = e.getId() == null;
        check(in.terminationDate() == null || !in.terminationDate().isBefore(in.hireDate()),
                "The termination date cannot be before the hire date");
        if (in.code() != null && !in.code().isBlank()) e.setCode(in.code().trim());
        else if (isNew) e.setCode(sequences.next("EMP"));
        e.setFirstName(in.firstName());
        e.setLastName(in.lastName());
        e.setEmail(in.email());
        e.setPhone(in.phone());
        e.setDepartment(db.getOptional(Department.class, in.departmentId()));
        e.setJobTitle(in.jobTitle());
        e.setHireDate(in.hireDate());
        e.setTerminationDate(in.terminationDate());
        e.setAnnualLeaveDays(in.annualLeaveDays());
        // Without the payroll permission the pay fields are neither shown nor changed.
        if (CurrentUser.has(Permission.PAYROLL_WRITE)) {
            e.setMonthlySalary(Money.orZero(in.monthlySalary()));
            e.setMonthlyAllowance(Money.orZero(in.monthlyAllowance()));
            e.setTaxRate(Money.orZero(in.taxRate()));
        } else if (isNew) {
            e.setMonthlySalary(BigDecimal.ZERO);
            e.setMonthlyAllowance(BigDecimal.ZERO);
            e.setTaxRate(BigDecimal.ZERO);
        }
        employees.saveAndFlush(e);
        audit.log(isNew ? "CREATE" : "UPDATE", "Employee", e.getCode(), e.fullName());
        return EmployeeView.of(e);
    }

    @GetMapping("/leave")
    @PreAuthorize("hasAuthority('HR_READ')")
    @Transactional(readOnly = true)
    public PageResult<LeaveView> leave(PageQuery query, @RequestParam(required = false) LeaveRequest.Status status) {
        return PageResult.of(leaves.search(query.like(), status, query.newestFirst()), LeaveView::of);
    }

    @PostMapping("/leave")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('HR_WRITE')")
    public LeaveView requestLeave(@Valid @RequestBody LeaveInput in) {
        Employee e = db.lock(Employee.class, in.employeeId());
        check(!in.endDate().isBefore(in.startDate()), "The end cannot be before the start");
        check(in.startDate().getYear() == in.endDate().getYear(), "Enter leave that crosses the year end as two requests");
        check(e.employedOn(in.startDate()) && e.employedOn(in.endDate()), e.fullName() + " is not employed in that period");
        int days = WorkDays.between(in.startDate(), in.endDate());
        check(days > 0, "The period contains no working days");
        check(leaves.activeBetween(e.getId(), in.startDate(), in.endDate()).isEmpty(),
                e.fullName() + " already has leave in that period");
        LeaveRequest r = new LeaveRequest();
        r.setEmployee(e);
        r.setType(in.type());
        r.setStartDate(in.startDate());
        r.setEndDate(in.endDate());
        r.setDays(days);
        r.setReason(in.reason());
        checkBalance(r);
        leaves.saveAndFlush(r);
        audit.log("CREATE", "Leave", e.fullName(), r.getType() + " " + r.getStartDate() + " to " + r.getEndDate());
        return LeaveView.of(r);
    }

    @PostMapping("/leave/{id}/{decision}")
    @PreAuthorize("hasAuthority('HR_WRITE')")
    public LeaveView decideLeave(@PathVariable Long id, @PathVariable String decision) {
        LeaveRequest r = db.lock(LeaveRequest.class, id);
        LeaveRequest.Status next = switch (decision) {
            case "approve" -> LeaveRequest.Status.APPROVED;
            case "reject" -> LeaveRequest.Status.REJECTED;
            case "cancel" -> LeaveRequest.Status.CANCELLED;
            default -> throw new NotFoundException("Action", decision);
        };
        boolean allowed = r.getStatus() == LeaveRequest.Status.PENDING
                || r.getStatus() == LeaveRequest.Status.APPROVED && next == LeaveRequest.Status.CANCELLED;
        check(allowed, "This request is already " + r.getStatus().name().toLowerCase());
        if (r.getType() == LeaveRequest.Type.UNPAID && next != LeaveRequest.Status.REJECTED
                && !(r.getStatus() == LeaveRequest.Status.PENDING && next == LeaveRequest.Status.CANCELLED)) {
            boolean paid = jdbc.sql("""
                            select exists (select 1 from payroll_run where status <> 'DRAFT' and period_start <= ?
                            and period_start + interval '1 month' > ?)""")
                    .params(r.getEndDate(), r.getStartDate()).query(Boolean.class).single();
            check(!paid, "Payroll for that month is already posted, so unpaid leave can no longer change");
        }
        if (next == LeaveRequest.Status.APPROVED) {
            db.lock(Employee.class, r.getEmployee().getId());
            checkBalance(r);
        }
        r.setStatus(next);
        r.setDecidedBy(CurrentUser.name());
        em.flush();
        audit.log(decision.toUpperCase(), "Leave", r.getEmployee().fullName(), r.getStartDate() + " to " + r.getEndDate());
        return LeaveView.of(r);
    }

    private void checkBalance(LeaveRequest r) {
        if (r.getType() != LeaveRequest.Type.ANNUAL) return;
        int year = r.getStartDate().getYear();
        int taken = leaves.activeBetween(r.getEmployee().getId(), LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).stream()
                .filter(o -> o.getType() == LeaveRequest.Type.ANNUAL && o.getStatus() == LeaveRequest.Status.APPROVED)
                .mapToInt(LeaveRequest::getDays).sum();
        int left = r.getEmployee().getAnnualLeaveDays() - taken;
        check(r.getDays() <= left, "%s has %d days of annual leave left in %d, %d requested".formatted(
                r.getEmployee().fullName(), left, year, r.getDays()));
    }

    @GetMapping("/attendance")
    @PreAuthorize("hasAuthority('HR_READ')")
    @Transactional(readOnly = true)
    public List<AttendanceRow> attendance(@RequestParam LocalDate date) {
        return jdbc.sql("""
                select e.id, e.first_name || ' ' || e.last_name employee_name, d.name department_name, a.status, a.check_in, a.check_out,
                  exists (select 1 from leave_request r where r.employee_id = e.id and r.status = 'APPROVED'
                          and :date between r.start_date and r.end_date) on_leave
                from employee e left join department d on d.id = e.department_id
                left join attendance a on a.employee_id = e.id and a.work_date = :date
                where e.hire_date <= :date and (e.termination_date is null or e.termination_date >= :date)
                order by employee_name, e.id""").param("date", date)
                .query((rs, n) -> new AttendanceRow(rs.getLong("id"), rs.getString("employee_name"), rs.getString("department_name"),
                        rs.getString("status") == null ? null : AttendanceStatus.valueOf(rs.getString("status")),
                        rs.getObject("check_in", LocalTime.class), rs.getObject("check_out", LocalTime.class),
                        rs.getBoolean("on_leave"))).list();
    }

    @PutMapping("/attendance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('HR_WRITE')")
    public void saveAttendance(@Valid @RequestBody AttendanceInput in) {
        check(!in.date().isAfter(LocalDate.now()), "Attendance cannot be recorded for a future date");
        for (AttendanceEntry a : in.entries()) {
            Employee e = db.get(Employee.class, a.employeeId());
            check(e.employedOn(in.date()), e.fullName() + " is not employed on that day");
            check(a.checkIn() == null || a.checkOut() == null || a.checkOut().isAfter(a.checkIn()),
                    e.fullName() + ": check-out must be after check-in");
            jdbc.sql("""
                    insert into attendance (employee_id, work_date, status, check_in, check_out) values (?, ?, ?, ?, ?)
                    on conflict (employee_id, work_date) do update
                    set status = excluded.status, check_in = excluded.check_in, check_out = excluded.check_out""")
                    .params(Arrays.asList(e.getId(), in.date(), a.status().name(), a.checkIn(), a.checkOut())).update();
        }
        audit.log("SAVE", "Attendance", in.date().toString(), in.entries().size() + " employees");
    }
}
