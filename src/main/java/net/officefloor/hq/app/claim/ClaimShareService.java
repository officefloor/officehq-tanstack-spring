package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A claim shared with other people on the sheet: each holder holds a percent (two decimals, above
 * 0.00) of the claim's due, the claim's shares adding up to at most 100.00. The claim's own person
 * and a person already holding a share of it cannot take one; a SETTLED, VOID or DELETED claim
 * cannot be shared. Sharing writes CLAIM_SHARED naming the claim, ending with=<holder> share=<share>.
 */
@Service
public class ClaimShareService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100).setScale(2);

    /** A holder of a share of a claim: their id, name as it stands now, and share (two decimals). */
    public record Holder(Long personId, String name, BigDecimal share) {
    }

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final ClaimShareRepository shares;
    private final Audit audit;

    public ClaimShareService(ClaimRepository claims, PersonRepository people, ClaimShareRepository shares,
            Audit audit) {
        this.claims = claims;
        this.people = people;
        this.shares = shares;
        this.audit = audit;
    }

    /** Gives the holder a share of the claim. */
    @Transactional
    public Claim share(String sheet, String user, Long personId, Long id, Long holderId, BigDecimal share) {
        Claim claim = claims.findByIdAndSheetIdAndPersonId(id, sheet, personId)
                .orElseThrow(() -> new ClaimNotFoundException(sheet, personId, id));
        Person owner = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        Person holder = people.findByIdAndSheetId(holderId, sheet)
                .orElseThrow(() -> new PersonNotFoundException(sheet, holderId));
        ClaimStatus status = claim.getStatus();
        if (status == ClaimStatus.SETTLED || status == ClaimStatus.VOID || status == ClaimStatus.DELETED) {
            throw new ClaimShareException("A " + status + " claim cannot be shared");
        }
        if (holder.getId().equals(claim.getPersonId())) {
            throw new ClaimShareException("A claim is not shared with its own person");
        }
        if (share.signum() <= 0 || share.stripTrailingZeros().scale() > 2) {
            throw new ClaimShareException("A share is above 0.00, with up to two decimals");
        }
        List<ClaimShare> held = shares.findByClaimIdOrderByIdAsc(claim.getId());
        BigDecimal total = share;
        for (ClaimShare s : held) {
            if (s.getPersonId().equals(holder.getId())) {
                throw new ClaimShareException(holder.getName() + " already holds a share of the claim");
            }
            total = total.add(s.getShare());
        }
        if (total.compareTo(HUNDRED) > 0) {
            throw new ClaimShareException("A claim's shares add up to at most 100.00");
        }
        shares.saveAndFlush(new ClaimShare(sheet, claim.getId(), holder.getId(), share.setScale(2)));
        audit.recordOnCommit("CLAIM_SHARED sheet=" + sheet + " by=" + user.strip() + " person=" + owner.getName()
                + " amount=" + claim.getAmount().setScale(2).toPlainString() + " date=" + claim.getDate()
                + (claim.getNumber() != null ? " number=" + claim.getNumber() : "")
                + " with=" + holder.getName() + " share=" + share.setScale(2).toPlainString());
        return claim;
    }

    /** Each claim's holders on the sheet, by claim id, in the order their shares were added. */
    @Transactional(readOnly = true)
    public Map<Long, List<Holder>> holders(String sheet) {
        Map<Long, String> names = new HashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheet)) {
            names.put(p.getId(), p.getName());
        }
        Map<Long, List<Holder>> out = new LinkedHashMap<>();
        for (ClaimShare s : shares.findBySheetIdOrderByIdAsc(sheet)) {
            out.computeIfAbsent(s.getClaimId(), k -> new ArrayList<>())
                    .add(new Holder(s.getPersonId(), names.getOrDefault(s.getPersonId(), ""), s.getShare()));
        }
        return out;
    }
}
