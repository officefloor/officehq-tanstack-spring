package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Settles several claims at once, all or nothing. Each selected claim is settled exactly as its
 *  Settle button would (one that goes to PENDING counts as settled), in list order (people in the
 *  order they were added, each person's claims newest first), all in one transaction. If any one of
 *  them is refused, the whole batch rolls back: none is settled, every one counts as refused and
 *  nothing is written. Otherwise the settled claims make the sheet's next batch, and after the
 *  claims' own lines one BATCH_SETTLED line is written. */
@Service
public class BulkSettleService {

    /** How many of the selected claims were settled and how many refused. */
    public record Result(int settled, int refused) {}

    private final ClaimService claimService;
    private final RoleService roles;
    private final Audit audit;
    private final TransactionTemplate tx;

    public BulkSettleService(ClaimService claimService, RoleService roles, Audit audit,
            PlatformTransactionManager transactions) {
        this.claimService = claimService;
        this.roles = roles;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactions);
    }

    /** One transaction for the whole batch: any refusal rolls every claim back. */
    public Result settle(String sheetId, String user, Collection<Long> ids) {
        Set<Long> wanted = new HashSet<>(ids);
        Result refusedAll = new Result(0, wanted.size());
        if (wanted.isEmpty() || roles.isViewer(sheetId, user) || roles.isArchived(sheetId)) {
            // A viewer, or anyone on an archived sheet, changes nothing: every selected claim is refused.
            return refusedAll;
        }
        List<Claim> selected = claimService.list(sheetId, user).stream()
                .filter(c -> wanted.contains(c.getId()))
                .sorted(Comparator.comparing(Claim::getPersonId).thenComparing(Claim::getListOrder, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Claim::getId, Comparator.reverseOrder()))
                .toList();
        if (selected.size() != wanted.size()) {
            // A selected id that is not a claim of this sheet is refused, and so then is every one.
            return refusedAll;
        }
        try {
            return tx.execute(status -> {
                List<Long> batch = new ArrayList<>();
                BigDecimal total = BigDecimal.ZERO;
                for (Claim c : selected) {
                    Claim saved = claimService.changeStatus(sheetId, user, c.getId(), ClaimStatus.SETTLED);
                    batch.add(saved.getId());
                    if (saved.getStatus() == ClaimStatus.SETTLED && saved.getSettledDue() != null) {
                        total = total.add(saved.getSettledDue());
                    }
                }
                long number = claimService.markSettleBatch(sheetId, user, batch);
                audit.recordChange("BATCH_SETTLED sheet=" + sheetId + " by=" + user + " batch=" + number
                        + " count=" + batch.size() + " total=" + total.setScale(2).toPlainString());
                return new Result(batch.size(), 0);
            });
        } catch (ResponseStatusException refused) {
            // Rolled back: nothing settled, nothing written.
            return refusedAll;
        }
    }
}
