package net.officefloor.hq.app.claims;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Opens or settles several claims at once. Each selected claim is opened in its own transaction, exactly as
 * its own open button would, in list order (people in the order added, each person's claims newest
 * first) so they are numbered in that order; one that cannot be opened is refused and left as it is.
 */
@Service
public class BulkClaimService {

    private final ClaimService claims;
    private final ClaimRepository repository;
    private final AccessService access;

    public BulkClaimService(ClaimService claims, ClaimRepository repository, AccessService access) {
        this.claims = claims;
        this.repository = repository;
        this.access = access;
    }

    public BulkOpenResult open(String sheetId, String user, List<Long> claimIds) {
        int[] counts = apply(sheetId, user, claimIds,
                claim -> claims.changeStatus(sheetId, user, claim.getId(), ClaimStatus.OPEN));
        return new BulkOpenResult(counts[0], counts[1]);
    }

    /**
     * Settles the selected claims, each exactly as its own settle button would, in list order; one
     * that a clerk's limit makes PENDING counts as settled, one that cannot be settled is refused.
     */
    public BulkSettleResult settle(String sheetId, String user, List<Long> claimIds) {
        List<Long> settled = new ArrayList<>();
        int[] counts = apply(sheetId, user, claimIds, claim -> {
            claims.changeStatus(sheetId, user, claim.getId(), ClaimStatus.SETTLED);
            settled.add(claim.getId());
        });
        // a press that settled at least one claim is a batch, numbered on the sheet
        claims.markSettleBatch(sheetId, settled);
        return new BulkSettleResult(counts[0], counts[1]);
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

    /** Applies {@code action} to each selected claim in list order: how many went through, how many were refused. */
    private int[] apply(String sheetId, String user, List<Long> claimIds, Consumer<Claim> action) {
        Set<Long> selected = new LinkedHashSet<>(claimIds);
        // a viewer changes nothing: the press goes through with every selected claim refused
        // so does anyone on an archived sheet
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new int[] {0, selected.size()};
        }
        List<Claim> ordered = repository.findBySheetIdOrderByListedDescIdDesc(sheetId).stream()
                .filter(c -> selected.contains(c.getId()))
                .sorted(Comparator.comparing(Claim::getPersonId)
                        .thenComparing(Claim::getListed, Comparator.reverseOrder()))
                .toList();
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
