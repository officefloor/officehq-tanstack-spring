package net.officefloor.hq.app.bulk;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Settles a selection of claims together, all or nothing. Each claim is settled by exactly the rules
 * of settling one claim, in list order, all within one transaction. A claim that goes to PENDING (a
 * clerk above the clerk limit) counts as settled; when any selected claim cannot be settled, the
 * whole transaction is rolled back: none is settled, every one counts as refused and nothing is
 * written. Otherwise the claims' own lines are followed by
 * {@code BATCH_SETTLED batch=<n> count=<claims in the batch> total=<frozen figures of those SETTLED>}.
 */
@Service
public class BulkSettleService {

    /** How many of the selected claims were settled and how many refused. */
    public record Result(int settled, int refused) {
    }

    private final ClaimService claims;
    private final PersonService people;
    private final RollupService rollup;
    private final SheetService sheets;
    private final Audit audit;
    private final TransactionTemplate transaction;

    public BulkSettleService(ClaimService claims, PersonService people, RollupService rollup,
            SheetService sheets, Audit audit, PlatformTransactionManager transactions) {
        this.sheets = sheets;
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** The number of the sheet's last settle batch; null when there has been none. */
    public Integer lastBatch(String sheet) {
        return sheets.lastSettleBatch(sheet);
    }

    public Result settle(String sheet, String user, Collection<Long> ids) {
        int selected = new HashSet<>(ids).size();
        Result refused = new Result(0, selected);
        if (selected == 0 || sheets.archived(sheet)) {
            return refused; // nothing changes on an archived sheet
        }
        return transaction.execute(status -> {
            List<Claim> chosen = BulkClaims.ordered(claims, people, sheet, ids);
            if (chosen.size() != selected) {
                status.setRollbackOnly(); // a selected claim not on the sheet cannot be settled
                return refused;
            }
            int batch = 0;
            BigDecimal total = BigDecimal.ZERO;
            for (Claim c : chosen) {
                Claim moved;
                try {
                    moved = rollup.change(sheet, user,
                            () -> claims.changeStatus(sheet, user, c.getPersonId(), c.getId(), ClaimStatus.SETTLED));
                } catch (RuntimeException refusal) {
                    status.setRollbackOnly(); // one refusal undoes them all
                    return refused;
                }
                if (batch == 0) {
                    batch = sheets.nextSettleBatch(sheet);
                }
                claims.markSettleBatch(moved, batch);
                if (moved.getStatus() == ClaimStatus.SETTLED && moved.getSettledDue() != null) {
                    total = total.add(moved.getSettledDue());
                }
            }
            audit.recordOnCommit("BATCH_SETTLED sheet=" + sheet + " by=" + user.strip() + " batch=" + batch
                    + " count=" + chosen.size() + " total=" + total.setScale(2).toPlainString());
            return new Result(chosen.size(), 0);
        });
    }
}
