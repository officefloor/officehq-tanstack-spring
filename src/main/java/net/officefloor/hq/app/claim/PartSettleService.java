package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Part-settles an OPEN claim: splits an amount off it exactly as the split button does, then settles
 * the new claim at once as the settle button does, all in one transaction, so a refused split or
 * settle refuses the whole action and changes nothing (nor writes any audit line).
 */
@Service
public class PartSettleService {

    private final ClaimService claims;
    private final RollupService rollup;

    public PartSettleService(ClaimService claims, RollupService rollup) {
        this.claims = claims;
        this.rollup = rollup;
    }

    /** Returns the new, settled (or PENDING) claim. */
    @Transactional
    public Claim settlePart(String sheet, String user, Long personId, Long id, BigDecimal amount) {
        claims.requirePartSettle(sheet, user, personId, id);
        Claim part = rollup.change(sheet, user, () -> claims.split(sheet, user, personId, id, amount));
        Long partId = part.getId();
        return rollup.change(sheet, user, () -> claims.settleSplitPart(sheet, user, personId, partId));
    }
}
