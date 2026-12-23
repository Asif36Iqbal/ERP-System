package com.erp.finance;

import com.erp.admin.CompanySettings;
import com.erp.common.*;
import com.erp.security.CurrentUser;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static com.erp.common.BusinessException.check;

/** The only way to write to the general ledger. Always joins the transaction of the business document. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class Ledger {
    private final AccountRepository accounts;
    private final JournalRepository journals;
    private final Sequences sequences;
    private final EntityManager em;

    private record Posting(Object account, BigDecimal debit, BigDecimal credit) {
    }

    /** Collects postings. Zero amounts are ignored and a negative amount goes to the other side. */
    public static class Draft {
        private final LocalDate date;
        private final String description;
        private String sourceType = "MANUAL";
        private Long sourceId;
        private String sourceNumber;
        private final List<Posting> postings = new ArrayList<>();

        public Draft(LocalDate date, String description) {
            this.date = date;
            this.description = description;
        }

        public Draft source(String type, Long id, String number) {
            sourceType = type;
            sourceId = id;
            sourceNumber = number;
            return this;
        }

        public Draft debit(AccountKey key, BigDecimal amount) {
            return add(key, amount);
        }

        public Draft debit(Account account, BigDecimal amount) {
            return add(account, amount);
        }

        public Draft credit(AccountKey key, BigDecimal amount) {
            return add(key, amount.negate());
        }

        public Draft credit(Account account, BigDecimal amount) {
            return add(account, amount.negate());
        }

        private Draft add(Object account, BigDecimal signed) {
            if (signed.signum() > 0) postings.add(new Posting(account, signed, Money.ZERO));
            if (signed.signum() < 0) postings.add(new Posting(account, Money.ZERO, signed.negate()));
            return this;
        }
    }

    /** @return the entry, or null when every amount was zero */
    public JournalEntry post(Draft d) {
        if (d.postings.isEmpty()) return null;
        BigDecimal debit = d.postings.stream().map(Posting::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = d.postings.stream().map(Posting::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
        check(debit.compareTo(credit) == 0, "Debits (" + debit + ") and credits (" + credit + ") must be equal");
        checkOpen(d.date);

        JournalEntry e = new JournalEntry();
        e.setNumber(sequences.next("JE"));
        e.setEntryDate(d.date);
        e.setDescription(d.description.length() > 255 ? d.description.substring(0, 255) : d.description);
        e.setSourceType(d.sourceType);
        e.setSourceId(d.sourceId);
        e.setSourceNumber(d.sourceNumber);
        e.setCreatedBy(CurrentUser.name());
        for (Posting p : d.postings) {
            Account a = p.account instanceof AccountKey k ? accounts.findBySystemKey(k) : (Account) p.account;
            e.getLines().add(new JournalLine(null, e, a, p.debit, p.credit));
        }
        return journals.save(e);
    }

    public JournalEntry reverse(JournalEntry original, LocalDate date) {
        check(!journals.existsByReversalOf(original), original.getNumber() + " is already reversed");
        Draft d = new Draft(date, "Reversal of " + original.getNumber() + ": " + original.getDescription())
                .source(original.getSourceType(), original.getSourceId(), original.getSourceNumber());
        original.getLines().forEach(l -> d.add(l.getAccount(), l.getCredit().subtract(l.getDebit())));
        JournalEntry reversal = post(d);
        reversal.setReversalOf(original);
        return reversal;
    }

    /** Reverses every live entry of a document that is being voided. */
    public void reverseSource(String type, Long id, LocalDate date) {
        journals.findActive(type, id).forEach(e -> reverse(e, date));
    }

    public void checkOpen(LocalDate date) {
        LocalDate closed = em.find(CompanySettings.class, (short) 1).getBooksClosedThrough();
        check(closed == null || date.isAfter(closed), "The books are closed through " + closed);
    }
}
