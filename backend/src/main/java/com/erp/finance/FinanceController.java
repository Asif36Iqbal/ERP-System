package com.erp.finance;

import com.erp.admin.AuditService;
import com.erp.common.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.erp.common.BusinessException.check;

@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
@Transactional
public class FinanceController {
    private final AccountRepository accounts;
    private final JournalRepository journals;
    private final Ledger ledger;
    private final AuditService audit;
    private final Db db;

    public record AccountView(Long id, String code, String name, AccountType type, boolean system, boolean control,
                              boolean cash, boolean active) {
        public static AccountView of(Account a) {
            return new AccountView(a.getId(), a.getCode(), a.getName(), a.getType(), a.getSystemKey() != null,
                    a.isControl(), a.isCash(), a.isActive());
        }
    }

    public record AccountInput(@NotBlank @Size(max = 20) String code, @NotBlank @Size(max = 120) String name,
                               @NotNull AccountType type, boolean cash, boolean active) {
    }

    public record JournalLineView(Long accountId, String accountCode, String accountName, BigDecimal debit, BigDecimal credit) {
    }

    public record JournalView(Long id, String number, LocalDate entryDate, String description, String sourceType,
                              String sourceNumber, String createdBy, String reversalOf, boolean reversed,
                              BigDecimal total, List<JournalLineView> lines) {
    }

    public record JournalLineInput(@NotNull Long accountId, @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal debit,
                                   @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal credit) {
    }

    public record JournalInput(@NotNull LocalDate entryDate, @NotBlank @Size(max = 255) String description,
                               @NotNull @Size(min = 2, max = 200) List<@Valid JournalLineInput> lines) {
    }

    /** Also used by people who enter bills and payments. */
    @GetMapping("/accounts")
    @PreAuthorize("hasAnyAuthority('FINANCE_READ','SALES_WRITE','PURCHASE_WRITE')")
    @Transactional(readOnly = true)
    public List<AccountView> accounts() {
        return accounts.findAll(Sort.by("code")).stream().map(AccountView::of).toList();
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('FINANCE_WRITE')")
    public AccountView createAccount(@Valid @RequestBody AccountInput in) {
        return saveAccount(new Account(), in, "CREATE");
    }

    @PutMapping("/accounts/{id}")
    @PreAuthorize("hasAuthority('FINANCE_WRITE')")
    public AccountView updateAccount(@PathVariable Long id, @Valid @RequestBody AccountInput in) {
        Account a = db.get(Account.class, id);
        check(a.getType() == in.type(), "The type of an existing account cannot be changed");
        check(a.getSystemKey() == null || in.active(), "Accounts used by automatic postings must stay active");
        return saveAccount(a, in, "UPDATE");
    }

    private AccountView saveAccount(Account a, AccountInput in, String action) {
        check(!in.cash() || in.type() == AccountType.ASSET, "Only asset accounts can be cash accounts");
        check(!in.cash() || !a.isControl(), "A control account cannot be a cash account");
        a.setCode(in.code());
        a.setName(in.name());
        a.setType(in.type());
        a.setCash(in.cash());
        a.setActive(in.active());
        accounts.saveAndFlush(a);
        audit.log(action, "Account", a.getCode());
        return AccountView.of(a);
    }

    @GetMapping("/journals")
    @PreAuthorize("hasAuthority('FINANCE_READ')")
    @Transactional(readOnly = true)
    public PageResult<JournalView> journals(PageQuery query, @RequestParam(required = false) String source) {
        return PageResult.of(journals.search(query.like(), source, query.newestFirst()), this::view);
    }

    @PostMapping("/journals")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('FINANCE_WRITE')")
    public JournalView createJournal(@Valid @RequestBody JournalInput in) {
        var draft = new Ledger.Draft(in.entryDate(), in.description());
        for (JournalLineInput l : in.lines()) {
            BigDecimal debit = Money.orZero(l.debit()), credit = Money.orZero(l.credit());
            check((debit.signum() == 0) != (credit.signum() == 0), "Each line needs either a debit or a credit");
            Account a = db.get(Account.class, l.accountId());
            check(a.isActive(), a.getName() + " is not active");
            check(!a.isControl(), a.getName() + " is a control account and only changes through its documents");
            draft.debit(a, debit).credit(a, credit);
        }
        JournalEntry e = ledger.post(draft);
        audit.log("POST", "Journal", e.getNumber());
        return view(e);
    }

    @PostMapping("/journals/{id}/reverse")
    @PreAuthorize("hasAuthority('FINANCE_WRITE')")
    public JournalView reverse(@PathVariable Long id) {
        JournalEntry e = db.lock(JournalEntry.class, id);
        check(e.getSourceType().equals("MANUAL"), "This entry belongs to " + e.getSourceNumber() + "; void that document instead");
        check(e.getReversalOf() == null, "A reversal cannot be reversed");
        JournalEntry r = ledger.reverse(e, LocalDate.now());
        audit.log("REVERSE", "Journal", e.getNumber());
        return view(r);
    }

    private JournalView view(JournalEntry e) {
        return new JournalView(e.getId(), e.getNumber(), e.getEntryDate(), e.getDescription(), e.getSourceType(),
                e.getSourceNumber(), e.getCreatedBy(), e.getReversalOf() == null ? null : e.getReversalOf().getNumber(),
                journals.existsByReversalOf(e),
                e.getLines().stream().map(JournalLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add),
                e.getLines().stream().map(l -> new JournalLineView(l.getAccount().getId(), l.getAccount().getCode(),
                        l.getAccount().getName(), l.getDebit(), l.getCredit())).toList());
    }
}
