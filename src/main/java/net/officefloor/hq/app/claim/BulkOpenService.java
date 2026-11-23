package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.Audit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Opens or settles many claims at once. Each claim is opened on its own, exactly as its Open button would, in
 * list order (people in their list order, newest claim first within a person); each settled claim
 * takes the next number in that order (an opened one has none until it is settled); a claim that cannot be opened is refused and left as it is.
 */
@Service
public class BulkOpenService {

    /** How many of the selected claims were opened and how many refused. */
    public record Result(int opened, int refused) {
    }

    private final ClaimService claims;
    private final PersonService people;

    private final TransactionTemplate transactions;
    private final Audit audit;

    public BulkOpenService(ClaimService claims, PersonService people, PlatformTransactionManager transactionManager,
            Audit audit) {
        this.transactions = new TransactionTemplate(transactionManager);
        this.audit = audit;
        this.claims = claims;
        this.people = people;
    }

    /** How many of the selected claims were settled (to SETTLED or PENDING) and how many refused. */
    public record SettleResult(int settled, int refused) {
    }

    /** Not one transaction: every claim opens (or is refused) in its own, through ClaimService. */
    public Result open(String sheetId, String user, Collection<Long> ids) {
        int[] counts = apply(sheetId, user, ids, ClaimStatus.OPEN);
        return new Result(counts[0], counts[1]);
    }

    /** All or nothing: settles every selected claim, each exactly as its Settle button would (a
     *  clerk above the limit sends it to PENDING, which counts as settled), in list order, in one
     *  transaction. If any one of them is refused, none is settled, every one counts as refused and
     *  nothing is written. A batch that goes through ends with one BATCH_SETTLED line. */
    public SettleResult settle(String sheetId, String user, Collection<Long> ids) {
        List<Long> order = ordered(sheetId, ids);
        SettleResult result = transactions.execute(status -> {
            // The batch's first settled claim gives out the sheet's next batch number, and every
            // claim it settles carries that number.
            Long batch = null;
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            for (Long id : order) {
                Claim settled;
                try {
                    settled = claims.settleInBatch(sheetId, user, id, batch);
                } catch (ResponseStatusException e) {
                    status.setRollbackOnly();
                    return new SettleResult(0, order.size());
                }
                batch = settled.getSettleBatch();
                if (settled.getStatus() == ClaimStatus.SETTLED && settled.getSettledDue() != null) {
                    total = total.add(settled.getSettledDue());
                }
            }
            if (batch != null) {
                audit.recordOnCommit("BATCH_SETTLED sheet=" + sheetId + " by=" + user + " batch=" + batch
                        + " count=" + order.size() + " total=" + total.toPlainString());
            }
            return new SettleResult(order.size(), 0);
        });
        return result;
    }

    /** How many of the selected claims were moved to another person and how many refused. */
    public record ReassignResult(int reassigned, int refused) {
    }

    /** Moves every selected claim that can be moved to {@code toPersonId}, each exactly as its
     *  Reassign button would and in its own transaction, in list order. */
    public ReassignResult reassign(String sheetId, String user, Collection<Long> ids, long toPersonId) {
        int done = 0;
        int refused = 0;
        for (Long id : ordered(sheetId, ids)) {
            try {
                claims.reassign(sheetId, user, id, toPersonId, true);
                done++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new ReassignResult(done, refused);
    }

    /** How many of the selected claims were re-dated and how many refused. */
    public record RedateResult(int redated, int refused) {
    }

    /** Re-dates every selected claim that can be re-dated to {@code date}, each exactly as its
     *  Re-date button would and in its own transaction, in list order. */
    public RedateResult redate(String sheetId, String user, Collection<Long> ids, LocalDate date) {
        int done = 0;
        int refused = 0;
        for (Long id : ordered(sheetId, ids)) {
            try {
                claims.redate(sheetId, user, id, date);
                done++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new RedateResult(done, refused);
    }

    /** How many of the selected claims were voided and how many refused. */
    public record VoidResult(int voided, int refused) {
    }

    /** Voids every selected claim that can be voided, each exactly as its Void button would (with
     *  the chosen reason, if any) and in its own transaction, in list order. */
    public VoidResult voidAll(String sheetId, String user, Collection<Long> ids, String reason) {
        int done = 0;
        int refused = 0;
        for (Long id : ordered(sheetId, ids)) {
            try {
                claims.changeStatus(sheetId, user, id, ClaimStatus.VOID, reason);
                done++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new VoidResult(done, refused);
    }

    /** Moves each selected claim to {@code status} in list order, each in its own transaction;
     *  answers {went through, refused}. */
    private int[] apply(String sheetId, String user, Collection<Long> ids, ClaimStatus status) {
        int done = 0;
        int refused = 0;
        for (Long id : ordered(sheetId, ids)) {
            try {
                claims.changeStatus(sheetId, user, id, status);
                done++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new int[] {done, refused};
    }

    /** The selected claim ids in list order: people in their list order, newest claim first. */
    private List<Long> ordered(String sheetId, Collection<Long> ids) {
        LinkedHashSet<Long> selected = new LinkedHashSet<>(ids);
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> listed = people.list(sheetId);
        for (int i = 0; i < listed.size(); i++) {
            personOrder.put(listed.get(i).getId(), i);
        }
        Map<Long, Claim> byId = new HashMap<>();
        Map<Long, Integer> listOrder = new HashMap<>();
        List<Claim> all = claims.list(sheetId);
        for (int i = 0; i < all.size(); i++) {
            Claim c = all.get(i);
            listOrder.put(c.getId(), i);
            if (selected.contains(c.getId())) {
                byId.put(c.getId(), c);
            }
        }
        return selected.stream()
                .sorted(Comparator.<Long>comparingInt(id -> byId.containsKey(id)
                                ? personOrder.getOrDefault(byId.get(id).getPersonId(), Integer.MAX_VALUE)
                                : Integer.MAX_VALUE)
                        .thenComparingInt(id -> listOrder.getOrDefault(id, Integer.MAX_VALUE))
                        .thenComparing(Comparator.<Long>reverseOrder()))
                .toList();
    }
}
