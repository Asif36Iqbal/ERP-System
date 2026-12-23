package com.erp.reporting;

import com.erp.billing.InvoiceKind;
import com.erp.common.Db;
import com.erp.finance.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.erp.common.BusinessException.check;

@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAuthority('FINANCE_READ')")
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ) // all queries of a report see the same data
public class ReportController {
    private final JdbcClient jdbc;
    private final Db db;

    public record TrialRow(Long accountId, String code, String name, AccountType type, BigDecimal debit, BigDecimal credit) {
    }

    public record TrialBalance(LocalDate asOf, List<TrialRow> rows, BigDecimal totalDebit, BigDecimal totalCredit) {
    }

    /** Amount is positive on the normal side of the account type. */
    public record AmountRow(Long accountId, String code, String name, AccountType type, BigDecimal amount) {
    }

    public record IncomeStatement(LocalDate from, LocalDate to, List<AmountRow> income, List<AmountRow> expenses,
                                  BigDecimal totalIncome, BigDecimal totalExpenses, BigDecimal profit) {
    }

    public record BalanceSheet(LocalDate asOf, List<AmountRow> assets, List<AmountRow> liabilities, List<AmountRow> equity,
                               BigDecimal earnings, BigDecimal totalAssets, BigDecimal totalLiabilities, BigDecimal totalEquity) {
    }

    public record LedgerRow(LocalDate date, String entryNumber, String description, String sourceNumber, BigDecimal debit,
                            BigDecimal credit, BigDecimal balance) {
    }

    public record AccountLedger(String code, String name, AccountType type, LocalDate from, LocalDate to, BigDecimal opening,
                                List<LedgerRow> rows, BigDecimal closing) {
    }

    public record AgingRow(Long partnerId, String name, BigDecimal current, BigDecimal days30, BigDecimal days60,
                           BigDecimal days90, BigDecimal older, BigDecimal total) {
    }

    @GetMapping("/trial-balance")
    public TrialBalance trialBalance(@RequestParam LocalDate asOf) {
        List<TrialRow> rows = jdbc.sql("""
                select a.id account_id, a.code, a.name, a.type, greatest(sum(l.debit - l.credit), 0) debit,
                  greatest(sum(l.credit - l.debit), 0) credit
                from journal_line l join journal_entry e on e.id = l.entry_id join account a on a.id = l.account_id
                where e.entry_date <= ? group by a.id having sum(l.debit - l.credit) <> 0 order by a.code""")
                .param(asOf).query(TrialRow.class).list();
        return new TrialBalance(asOf, rows, rows.stream().map(TrialRow::debit).reduce(BigDecimal.ZERO, BigDecimal::add),
                rows.stream().map(TrialRow::credit).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @GetMapping("/income-statement")
    public IncomeStatement incomeStatement(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        check(!to.isBefore(from), "The end cannot be before the start");
        List<AmountRow> all = amounts(from, to);
        List<AmountRow> income = ofType(all, AccountType.INCOME), expenses = ofType(all, AccountType.EXPENSE);
        BigDecimal in = sum(income), out = sum(expenses);
        return new IncomeStatement(from, to, income, expenses, in, out, in.subtract(out));
    }

    /** Income and expenses that were never closed to an equity account are shown as earnings to date. */
    @GetMapping("/balance-sheet")
    public BalanceSheet balanceSheet(@RequestParam LocalDate asOf) {
        List<AmountRow> all = amounts(LocalDate.of(1900, 1, 1), asOf);
        BigDecimal earnings = sum(ofType(all, AccountType.INCOME)).subtract(sum(ofType(all, AccountType.EXPENSE)));
        List<AmountRow> assets = ofType(all, AccountType.ASSET), liabilities = ofType(all, AccountType.LIABILITY),
                equity = ofType(all, AccountType.EQUITY);
        return new BalanceSheet(asOf, assets, liabilities, equity, earnings, sum(assets), sum(liabilities), sum(equity).add(earnings));
    }

    @GetMapping("/account-ledger")
    public AccountLedger accountLedger(@RequestParam Long accountId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        Account a = db.get(Account.class, accountId);
        BigDecimal sign = a.getType().debitNormal() ? BigDecimal.ONE : BigDecimal.ONE.negate();
        BigDecimal opening = jdbc.sql("""
                select coalesce(sum(l.debit - l.credit), 0) from journal_line l join journal_entry e on e.id = l.entry_id
                where l.account_id = ? and e.entry_date < ?""").params(accountId, from).query(BigDecimal.class).single().multiply(sign);
        List<LedgerRow> rows = jdbc.sql("""
                select e.entry_date date, e.number entry_number, e.description, e.source_number, l.debit, l.credit,
                  :opening + :sign * sum(l.debit - l.credit) over (order by e.entry_date, e.id, l.id) balance
                from journal_line l join journal_entry e on e.id = l.entry_id
                where l.account_id = :id and e.entry_date between :from and :to order by e.entry_date, e.id, l.id""")
                .param("opening", opening).param("sign", sign).param("id", accountId).param("from", from).param("to", to)
                .query(LedgerRow.class).list();
        return new AccountLedger(a.getCode(), a.getName(), a.getType(), from, to, opening, rows,
                rows.isEmpty() ? opening : rows.getLast().balance());
    }

    /** Open invoices today, grouped by how long they are overdue. */
    @GetMapping("/aging")
    public List<AgingRow> aging(@RequestParam InvoiceKind kind) {
        return jdbc.sql("""
                select coalesce(c.id, s.id) partner_id, coalesce(c.name, s.name) as name,
                  coalesce(sum(i.bal) filter (where i.late <= 0), 0) as current,
                  coalesce(sum(i.bal) filter (where i.late between 1 and 30), 0) days30,
                  coalesce(sum(i.bal) filter (where i.late between 31 and 60), 0) days60,
                  coalesce(sum(i.bal) filter (where i.late between 61 and 90), 0) days90,
                  coalesce(sum(i.bal) filter (where i.late > 90), 0) older,
                  sum(i.bal) total
                from (select *, total - amount_paid bal, current_date - due_date late from invoice
                      where kind = ? and status in ('OPEN', 'PARTIALLY_PAID')) i
                left join customer c on c.id = i.customer_id left join supplier s on s.id = i.supplier_id
                group by 1, 2 order by total desc""").param(kind.name()).query(AgingRow.class).list();
    }

    private List<AmountRow> amounts(LocalDate from, LocalDate to) {
        return jdbc.sql("""
                select a.id account_id, a.code, a.name, a.type,
                  sum(l.debit - l.credit) * case when a.type in ('ASSET', 'EXPENSE') then 1 else -1 end amount
                from journal_line l join journal_entry e on e.id = l.entry_id join account a on a.id = l.account_id
                where e.entry_date between ? and ? group by a.id having sum(l.debit - l.credit) <> 0 order by a.code""")
                .params(from, to).query(AmountRow.class).list();
    }

    private static List<AmountRow> ofType(List<AmountRow> rows, AccountType type) {
        return rows.stream().filter(r -> r.type() == type).toList();
    }

    private static BigDecimal sum(List<AmountRow> rows) {
        return rows.stream().map(AmountRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
