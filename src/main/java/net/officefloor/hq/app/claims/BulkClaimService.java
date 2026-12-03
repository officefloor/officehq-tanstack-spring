package net.officefloor.hq.app.claims;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.HashMap;
import java.util.Map;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Opens or settles several claims at once. Each selected claim is opened in its own transaction, exactly as
 * its own open button would, in list order (people by their position in the list, each person's claims
 * newest first) so they are numbered in that order; one that cannot be opened is refused and left as it is.
 */
@Service
public class BulkClaimService {

    private final ClaimService claims;
    private final ClaimRepository repository;
    private final AccessService access;
    private final PersonRepository people;
    private final TransactionTemplate transactions;

    public BulkClaimService(ClaimService claims, ClaimRepository repository, AccessService access,
            PersonRepository people, PlatformTransactionManager transactionManager) {
        this.people = people;
        this.claims = claims;
        this.repository = repository;
        this.access = access;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public BulkOpenResult open(String sheetId, String user, List<Long> claimIds) {
        int[] counts = apply(sheetId, user, claimIds,
                claim -> claims.changeStatus(sheetId, user, claim.getId(), ClaimStatus.OPEN));
        return new BulkOpenResult(counts[0], counts[1]);
    }

    /**
     * Settles the selected claims all or nothing, in one transaction: each exactly as its own settle
     * button would, in list order (one that a clerk's limit makes PENDING counts as settled), then
     * the batch is numbered and recorded. If any one cannot be settled, nothing is changed or
     * written and every selected claim counts as refused.
     */
    public BulkSettleResult settle(String sheetId, String user, List<Long> claimIds) {
        Set<Long> selected = new LinkedHashSet<>(claimIds);
        if (selected.isEmpty()) {
            return new BulkSettleResult(0, 0);
        }
        BulkSettleResult allRefused = new BulkSettleResult(0, selected.size());
        // a viewer changes nothing: the press goes through with every selected claim refused
        // so does anyone on an archived sheet
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return allRefused;
        }
        BulkSettleResult result = transactions.execute(status -> {
            List<Claim> ordered = inListOrder(sheetId, selected);
            // a selected id not on this sheet cannot be settled
            if (ordered.size() != selected.size()) {
                return allRefused;
            }
            List<Long> settled = new ArrayList<>();
            try {
                for (Claim claim : ordered) {
                    claims.changeStatus(sheetId, user, claim.getId(), ClaimStatus.SETTLED);
                    settled.add(claim.getId());
                }
            } catch (ResponseStatusException e) {
                // one refusal refuses them all: roll back every change and every audit line
                status.setRollbackOnly();
                return allRefused;
            }
            claims.markSettleBatch(sheetId, user, settled);
            return new BulkSettleResult(settled.size(), 0);
        });
        return result == null ? allRefused : result;
    }

    /**
     * Moves the selected claims to another person, each exactly as its own reassign button would
     * (same CLAIM_REASSIGNED and rollup lines), in list order; one that cannot be moved is refused.
     */
    public BulkReassignResult reassign(String sheetId, String user, List<Long> claimIds, long toPersonId) {
        int[] counts = apply(sheetId, user, claimIds,
                claim -> claims.reassign(sheetId, user, claim.getId(), toPersonId, true));
        return new BulkReassignResult(counts[0], counts[1]);
    }

    /**
     * Re-dates the selected claims, each exactly as its own re-date button would (who may, which
     * statuses, closed periods, the same CLAIM_REDATED and rollup lines), in list order; one that
     * cannot be re-dated is refused and left as it is.
     */
    public BulkRedateResult redate(String sheetId, String user, List<Long> claimIds, String date) {
        int[] counts = apply(sheetId, user, claimIds,
                claim -> claims.redate(sheetId, user, claim.getId(), date));
        return new BulkRedateResult(counts[0], counts[1]);
    }

    /**
     * Voids the selected claims, each exactly as its own void button would (who may, which
     * statuses, closed periods, the reason rule, the same CLAIM_VOIDED and rollup lines), in list
     * order; one that cannot be voided is refused and left as it is.
     */
    public BulkVoidResult voidAll(String sheetId, String user, List<Long> claimIds, String reason) {
        String why = reason == null || reason.isBlank() ? null : reason;
        int[] counts = apply(sheetId, user, claimIds,
                claim -> claims.changeStatus(sheetId, user, claim.getId(), ClaimStatus.VOID, why));
        return new BulkVoidResult(counts[0], counts[1]);
    }

    /** The selected claims on this sheet in list order: people by position, each person's newest first. */
    private List<Claim> inListOrder(String sheetId, Set<Long> selected) {
        Map<Long, Integer> place = new HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            place.put(p.getId(), place.size());
        }
        return repository.findBySheetIdOrderByListedDescIdDesc(sheetId).stream()
                .filter(c -> selected.contains(c.getId()))
                .sorted(Comparator.comparing((Claim c) -> place.getOrDefault(c.getPersonId(), Integer.MAX_VALUE))
                        .thenComparing(Claim::getListed, Comparator.reverseOrder()))
                .toList();
    }

    /** Applies {@code action} to each selected claim in list order: how many went through, how many were refused. */
    private int[] apply(String sheetId, String user, List<Long> claimIds, Consumer<Claim> action) {
        Set<Long> selected = new LinkedHashSet<>(claimIds);
        // a viewer changes nothing: the press goes through with every selected claim refused
        // so does anyone on an archived sheet
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new int[] {0, selected.size()};
        }
        List<Claim> ordered = inListOrder(sheetId, selected);
        // a selected id not on this sheet cannot be opened
        int refused = selected.size() - ordered.size();
        int done = 0;
        for (Claim claim : ordered) {
            try {
                action.accept(claim);
                done++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new int[] {done, refused};
    }
}
