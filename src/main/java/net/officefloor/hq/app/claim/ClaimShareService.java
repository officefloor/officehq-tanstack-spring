package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Sharing a claim with other people on the sheet: each holder holds a share percent of the claim.
 *  Their part (the amount times the share ÷ 100, times the rate of their own grade in force on the
 *  claim's date ÷ 100, rounded like the claim; 0.00 without a rate; of the frozen due once settled)
 *  counts in their due-, settled- and open-totals instead of the claim's own person's. */
@Service
public class ClaimShareService {

    /** A holder of a claim's share: the person and their share percent (two decimals). */
    public record ShareView(long personId, String share) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final ClaimShareRepository shares;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public ClaimShareService(ClaimRepository claims, PersonRepository people, ClaimShareRepository shares,
            SheetService sheets, Audit audit, RollupService rollup) {
        this.claims = claims;
        this.people = people;
        this.shares = shares;
        this.sheets = sheets;
        this.audit = audit;
        this.rollup = rollup;
    }

    /** Shares the claim with a person on the sheet. Refuses (409) a SETTLED, VOID or DELETED claim, a
     *  share not above 0.00, the claim's own person, a person already holding a share of it, and a
     *  share that would take the claim's shares above 100.00 in total. */
    @Transactional
    public Claim share(String sheetId, String user, long id, long personId, BigDecimal share) {
        sheets.lock(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Claim claim = claims.findForUpdate(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        ClaimStatus status = claim.getStatus();
        if (status == ClaimStatus.SETTLED || status == ClaimStatus.VOID || status == ClaimStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + status + " claim cannot be shared");
        }
        if (share == null || share.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a share is above 0.00, with two decimals");
        }
        Person owner = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Person holder = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such person on the sheet"));
        if (holder.getId().equals(owner.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim cannot be shared with its own person");
        }
        List<ClaimShare> held = shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claim.getId());
        if (held.stream().anyMatch(s -> s.getPersonId().equals(holder.getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, holder.getName() + " already holds a share");
        }
        BigDecimal total = held.stream().map(ClaimShare::getShare).reduce(share, BigDecimal::add);
        if (total.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the shares would total more than 100.00");
        }
        BigDecimal scaled = share.setScale(2);
        shares.saveAndFlush(new ClaimShare(sheetId, claim.getId(), holder.getId(), scaled));
        audit.recordChange("CLAIM_SHARED sheet=" + sheetId + " by=" + user + " person=" + owner.getName()
                + " amount=" + claim.getAmount().setScale(2).toPlainString() + " date=" + claim.getDate()
                + (claim.getNumber() != null ? " number=" + claim.getNumber() : "")
                + " with=" + holder.getName() + " share=" + scaled.toPlainString());
        rollup.recordMoves(sheetId, user, before);
        return claim;
    }

    /** Each claim's holders, in the order they were added, by claim id. */
    @Transactional(readOnly = true)
    public Map<Long, List<ShareView>> sharesByClaim(String sheetId) {
        Map<Long, List<ShareView>> out = new HashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheetId)) {
            out.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>())
                    .add(new ShareView(s.getPersonId(), s.getShare().setScale(2).toPlainString()));
        }
        return out;
    }

    /** A claim's holders, in the order they were added. */
    @Transactional(readOnly = true)
    public List<ShareView> sharesOf(String sheetId, long claimId) {
        return shares.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, claimId).stream()
                .map(s -> new ShareView(s.getPersonId(), s.getShare().setScale(2).toPlainString())).toList();
    }
}
