package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.Audit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Actions on many selected claims at once. Each claim is changed in its own transaction (through
 * {@link ClaimService}), so one that is refused writes nothing and leaves the others to go through —
 * except a bulk settle, which is all or nothing.
 */
@Service
public class ClaimBulkService {

    /** How many of the selected claims were opened and how many were refused. */
    public record BulkResult(int opened, int refused) {
    }

    private final ClaimService claims;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public ClaimBulkService(ClaimService claims, PersonRepository people, SheetService sheets, Audit audit) {
        this.audit = audit;
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
    }

    /** How many of the selected claims were settled (or made PENDING) and how many were refused. */
    /** `batch` the number of the batch it made, null when it settled none. */
    public record BulkSettleResult(int settled, int refused, Integer batch) {
    }

    /**
     * Open the selected claims in list order (the people in their list order, newest claim first
     * within a person), each numbered as it opens; a claim that cannot be opened is left as it is
     * and counted as refused, as is a selected id that is not one of the sheet's claims.
     */
    public BulkResult open(String sheetId, String user, Collection<Long> ids) {
        int[] done = apply(sheetId, user, ids, ClaimStatus.OPEN);
        return new BulkResult(done[0], done[1]);
    }

    /**
     * Settle the selected claims, all or nothing: if any of them cannot be settled by the user (any
     * refusal a single settle would give, or a selected id that is not one of the sheet's claims),
     * none is settled, every one counts as refused and nothing is written. Otherwise each is settled
     * in list order by the rules of settling one claim (one going to PENDING counts as settled), all
     * in one transaction, and after the claims' own lines BATCH_SETTLED is written with the batch
     * number, the claims in it and the frozen figures of those SETTLED added up.
     */
    @Transactional
    public BulkSettleResult settle(String sheetId, String user, Collection<Long> ids) {
        Set<Long> selected = Set.copyOf(ids);
        List<Claim> ordered = ordered(sheetId, selected);
        if (ordered.size() < selected.size()) {
            return new BulkSettleResult(0, selected.size(), null);
        }
        if (ordered.isEmpty()) {
            return new BulkSettleResult(0, 0, null);
        }
        int batch = sheets.nextSettleBatch(sheetId);
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Claim claim : ordered) {
            Claim settled;
            try {
                settled = claims.changeStatus(sheetId, user, claim.getId(), ClaimStatus.SETTLED, null, batch);
            } catch (RuntimeException e) {
                // one refused: roll the whole batch back, writing nothing (audit lines wait for the commit)
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                return new BulkSettleResult(0, selected.size(), null);
            }
            if (settled.getStatus() == ClaimStatus.SETTLED && settled.getSettledDue() != null) {
                total = total.add(settled.getSettledDue());
            }
        }
        audit.change("BATCH_SETTLED", sheetId, user, "batch=" + batch, "count=" + ordered.size(),
                "total=" + total.setScale(2).toPlainString());
        return new BulkSettleResult(ordered.size(), 0, batch);
    }

    /** How many of the selected claims were moved to another person and how many were refused. */
    public record BulkReassignResult(int reassigned, int refused) {
    }

    /**
     * Move the selected claims to the person in list order, each by the rules of moving one claim
     * (each with its own CLAIM_REASSIGNED and rollup lines); a claim that cannot be moved is left as it
     * is and counted as refused, as is a selected id that is not one of the sheet's claims.
     */
    public BulkReassignResult reassign(String sheetId, String user, Collection<Long> ids, Long toPersonId) {
        int[] done = apply(sheetId, user, ids, id -> claims.reassign(sheetId, user, id, toPersonId, true));
        return new BulkReassignResult(done[0], done[1]);
    }

    /** How many of the selected claims were re-dated and how many were refused. */
    public record BulkRedateResult(int redated, int refused) {
    }

    /**
     * Re-date the selected claims to the date in list order, each by the rules of re-dating one claim
     * (each with its own CLAIM_REDATED and rollup lines); a claim that cannot be re-dated is left as it
     * is and counted as refused, as is a selected id that is not one of the sheet's claims. A date left
     * out is the sheet's today.
     */
    public BulkRedateResult redate(String sheetId, String user, Collection<Long> ids, java.time.LocalDate date) {
        java.time.LocalDate to = date != null ? date : claims.today(sheetId);
        int[] done = apply(sheetId, user, ids, id -> claims.redate(sheetId, user, id, to));
        return new BulkRedateResult(done[0], done[1]);
    }

    /** How many of the selected claims were voided and how many were refused. */
    public record BulkVoidResult(int voided, int refused) {
    }

    /**
     * Void the selected claims in list order, each by the rules of voiding one claim with the reason
     * chosen from the sheet's list (null or blank: none), each with its own CLAIM_VOIDED and rollup
     * lines; a claim that cannot be voided is left as it is and counted as refused, as is a selected id
     * that is not one of the sheet's claims.
     */
    public BulkVoidResult voidAll(String sheetId, String user, Collection<Long> ids, String reason) {
        int[] done = apply(sheetId, user, ids,
                id -> claims.changeStatus(sheetId, user, id, ClaimStatus.VOID, reason));
        return new BulkVoidResult(done[0], done[1]);
    }

    /** Change each selected claim's status in list order: how many went through and how many were refused. */
    private int[] apply(String sheetId, String user, Collection<Long> ids, ClaimStatus next) {
        return apply(sheetId, user, ids, id -> claims.changeStatus(sheetId, user, id, next));
    }

    /** Apply the change to each selected claim in list order: how many went through and how many were refused. */
    private int[] apply(String sheetId, String user, Collection<Long> ids, Consumer<Long> change) {
        Set<Long> selected = Set.copyOf(ids);
        List<Claim> ordered = ordered(sheetId, selected);
        int passed = 0;
        int refused = selected.size() - ordered.size();
        for (Claim claim : ordered) {
            try {
                change.accept(claim.getId());
                passed++;
            } catch (RuntimeException e) {
                // refused (wrong status, dated in a closed period, self-settle, ...): its transaction wrote nothing
                refused++;
            }
        }
        return new int[] {passed, refused};
    }

    /** The sheet's selected claims in list order (the people in their list order, each person's claims in theirs). */
    private List<Claim> ordered(String sheetId, Set<Long> selected) {
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> listed = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId);
        for (int i = 0; i < listed.size(); i++) {
            personOrder.put(listed.get(i).getId(), i);
        }
        List<Claim> ordered = new ArrayList<>(claims.list(sheetId).stream()
                .filter(c -> selected.contains(c.getId())).toList());
        // a stable sort by person keeps each person's claims in their list order (newest listed first,
        // so a claim moved to them comes before the claims they already had)
        ordered.sort(Comparator
                .comparing((Claim c) -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE)));
        return ordered;
    }
}
