package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Sharing a claim with other people on the sheet: each holder takes a percent of the claim's due into
 * their due-total (see {@link RollupService}), the claim's own person keeping the rest.
 */
@Service
public class ClaimShareService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final ClaimShareRepository shares;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RollupService rollup;
    private final Audit audit;

    public ClaimShareService(ClaimShareRepository shares, ClaimRepository claims, PersonRepository people,
            RollupService rollup, Audit audit) {
        this.shares = shares;
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
        this.audit = audit;
    }

    /** Every claim's shares on a sheet, each claim's in the order added, by claim id. */
    @Transactional(readOnly = true)
    public Map<Long, List<ClaimShare>> shares(String sheetId) {
        Map<Long, List<ClaimShare>> byClaim = new LinkedHashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            byClaim.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>()).add(s);
        }
        return byClaim;
    }

    /** A claim's shares, in the order added. */
    @Transactional(readOnly = true)
    public List<ClaimShare> shares(String sheetId, Long claimId) {
        return shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
    }

    /**
     * Share a claim with a person on the sheet at a percent (more than 0.00). Refused (409) for a
     * SETTLED, VOID or DELETED claim, the claim's own person, a person already holding a share of it,
     * and a share that would take the claim's shares above 100.00 in all.
     */
    @Transactional
    public Claim share(String sheetId, Long claimId, Long personId, BigDecimal pct, String by) {
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findWithLockByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        ClaimStatus status = claim.getStatus();
        if (status == ClaimStatus.SETTLED || status == ClaimStatus.VOID || status == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + status + " claim cannot be shared");
        }
        Person owner = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person holder = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (holder.getId().equals(owner.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim cannot be shared with its own person");
        }
        if (pct == null || pct.signum() <= 0 || pct.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share is a percent above 0.00, two decimals");
        }
        List<ClaimShare> held = shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId);
        if (held.stream().anyMatch(s -> s.getPersonId().equals(holder.getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that person already holds a share of the claim");
        }
        BigDecimal total = held.stream().map(ClaimShare::getPct).reduce(pct, BigDecimal::add);
        if (total.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim's shares cannot total more than 100.00");
        }
        ClaimShare saved = shares.saveAndFlush(new ClaimShare(sheetId, claimId, holder.getId(), pct));
        audit.change("CLAIM_SHARED", sheetId, by, "person", owner.getName(),
                "amount", claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                "date", claim.getDate(), "with", holder.getName(), "share", saved.getPct().toPlainString());
        rollup.report(sheetId, by, before);
        return claim;
    }
}
