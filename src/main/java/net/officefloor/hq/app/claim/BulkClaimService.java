package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Status changes to many claims at once, through {@link ClaimService}. Opening and reassigning change
 * each claim in its own transaction, so one that is refused changes (and audits) nothing while the
 * others go through; a bulk settle is all or nothing, in one transaction.
 */
@Service
public class BulkClaimService {

    /** How many claims a bulk action changed and how many it refused. */
    public record Result(int done, int refused) {
    }

    private final ClaimService service;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final AccessService access;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public BulkClaimService(ClaimService service, ClaimRepository claims, PersonRepository people, AccessService access,
            ApplicationEventPublisher events, PlatformTransactionManager txManager) {
        this.access = access;
        this.events = events;
        this.tx = new TransactionTemplate(txManager);
        this.service = service;
        this.claims = claims;
        this.people = people;
    }

    /**
     * Open each of the claims that can be opened, in list order (the order of people, newest claim
     * first within a person), so they are numbered in that order; any other is left as it is.
     */
    public Result open(String sheetId, Collection<Long> ids, String user) {
        return each(sheetId, ids, ClaimStatus.OPEN, user);
    }

    /**
     * Settle the claims all or nothing, in one transaction: each in list order by exactly the rules of
     * settling one claim (one that goes to PENDING counts as settled). If any one cannot be settled
     * (or is not on the sheet), the whole transaction rolls back: none is settled, every one counts as
     * refused and nothing is written. Otherwise, after the claims' own lines, one BATCH_SETTLED line
     * gives the batch number, how many claims it holds and the frozen figures of those SETTLED added up.
     */
    public Result settle(String sheetId, Collection<Long> ids, String user) {
        int selected = (int) ids.stream().distinct().count();
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new Result(0, selected);
        }
        Result result = tx.execute(status -> {
            List<Claim> ordered = ordered(sheetId, ids);
            if (ordered.size() < selected) {
                status.setRollbackOnly();
                return null;
            }
            Long batch = null;
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            for (Claim c : ordered) {
                Claim saved;
                try {
                    saved = service.settleInBatch(sheetId, c.getId(), user, batch);
                } catch (ResponseStatusException e) {
                    status.setRollbackOnly();
                    return null;
                }
                batch = saved.getSettleBatch();
                if (saved.getStatus() == ClaimStatus.SETTLED && saved.getSettledDue() != null) {
                    total = total.add(saved.getSettledDue());
                }
            }
            if (batch != null) {
                events.publishEvent(new AuditEvent("BATCH_SETTLED", sheetId, user.strip(), "batch=" + batch,
                        "count=" + ordered.size(), "total=" + total.setScale(2).toPlainString()));
            }
            return new Result(ordered.size(), 0);
        });
        return result != null ? result : new Result(0, selected);
    }

    /**
     * Move each of the claims to the person, in list order, by exactly the rules of moving one claim
     * (each in its own transaction, with its own CLAIM_REASSIGNED and rollup lines); one that cannot be
     * moved is left as it is and refused.
     */
    public Result reassign(String sheetId, Collection<Long> ids, Long toPersonId, String user) {
        return each(sheetId, ids, user, c -> service.reassign(sheetId, c.getId(), toPersonId, user, true));
    }

    /**
     * Re-date each of the claims to the date, in list order, by exactly the rules of re-dating one claim
     * (each in its own transaction, with its own CLAIM_REDATED and rollup lines); one that cannot be
     * re-dated is left as it is and refused.
     */
    public Result redate(String sheetId, Collection<Long> ids, java.time.LocalDate date, String user) {
        return each(sheetId, ids, user, c -> service.redate(sheetId, c.getId(), date, user));
    }

    /**
     * Void each of the claims, with the reason (null: none), in list order, by exactly the rules of
     * voiding one claim (each in its own transaction, with its own CLAIM_VOIDED and rollup lines); one
     * that cannot be voided is left as it is and refused.
     */
    public Result voidAll(String sheetId, Collection<Long> ids, String reason, String user) {
        return each(sheetId, ids, user, c -> service.changeStatus(sheetId, c.getId(), ClaimStatus.VOID, user, reason));
    }

    /** Move each claim to {@code next} in list order, each in its own transaction. */
    private Result each(String sheetId, Collection<Long> ids, ClaimStatus next, String user) {
        return each(sheetId, ids, user, c -> service.changeStatus(sheetId, c.getId(), next, user));
    }

    /** Apply the action to each claim in list order; one it refuses (or that is not on the sheet) is counted refused. */
    private Result each(String sheetId, Collection<Long> ids, String user, Consumer<Claim> action) {
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, changes nothing: every selected claim is refused, and the action itself goes through.
            return new Result(0, (int) ids.stream().distinct().count());
        }
        List<Long> distinct = ids.stream().distinct().toList();
        List<Claim> ordered = ordered(sheetId, distinct);
        int refused = distinct.size() - ordered.size();
        int done = 0;
        for (Claim c : ordered) {
            try {
                action.accept(c);
                done++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new Result(done, refused);
    }

    /** The claims of these ids that are on the sheet, in list order (people in order, newest claim first within a person). */
    private List<Claim> ordered(String sheetId, Collection<Long> ids) {
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> all = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        for (int i = 0; i < all.size(); i++) {
            personOrder.put(all.get(i).getId(), i);
        }
        return ids.stream().distinct()
                .map(id -> claims.findByIdAndSheetId(id, sheetId).orElse(null))
                .filter(c -> c != null)
                .sorted(Comparator.<Claim>comparingInt(c -> personOrder.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                        .thenComparing(Claim::getListSeq, Comparator.reverseOrder()))
                .toList();
    }
}
