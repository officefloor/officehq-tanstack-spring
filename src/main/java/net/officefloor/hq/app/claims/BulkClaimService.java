package net.officefloor.hq.app.claims;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Opens several claims at once. Each selected claim is opened in its own transaction, exactly as
 * its own open button would, in list order (people in the order added, each person's claims newest
 * first) so they are numbered in that order; one that cannot be opened is refused and left as it is.
 */
@Service
public class BulkClaimService {

    private final ClaimService claims;
    private final ClaimRepository repository;

    public BulkClaimService(ClaimService claims, ClaimRepository repository) {
        this.claims = claims;
        this.repository = repository;
    }

    public BulkOpenResult open(String sheetId, String user, List<Long> claimIds) {
        Set<Long> selected = new LinkedHashSet<>(claimIds);
        List<Claim> ordered = repository.findBySheetIdOrderByListedDescIdDesc(sheetId).stream()
                .filter(c -> selected.contains(c.getId()))
                .sorted(Comparator.comparing(Claim::getPersonId)
                        .thenComparing(Claim::getListed, Comparator.reverseOrder()))
                .toList();
        // a selected id not on this sheet cannot be opened
        int refused = selected.size() - ordered.size();
        int opened = 0;
        for (Claim claim : ordered) {
            try {
                claims.changeStatus(sheetId, user, claim.getId(), ClaimStatus.OPEN);
                opened++;
            } catch (ResponseStatusException e) {
                refused++;
            }
        }
        return new BulkOpenResult(opened, refused);
    }
}
