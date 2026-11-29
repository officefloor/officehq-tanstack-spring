package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Set;
import java.util.function.IntSupplier;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetArchiveService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Settles the selected claims together, all or nothing, in one transaction: in list order — the people in the
 * order the list shows them, a person's claims newest first — by exactly the rules of settling one claim. A claim
 * that goes to PENDING counts as settled; if any claim cannot be settled, none is, every selected claim counts as
 * refused and nothing is written. Otherwise, after the claims' own lines, BATCH_SETTLED is written with the batch
 * number, how many claims it settled and the frozen figures of those left SETTLED, added up. A bulk settle that settles at least one claim is a batch: it takes the sheet's next
 * batch number (1, 2, ...) with its first settled claim, and each claim it settles keeps that number.
 */
@Service
public class BulkSettleService {

    /** How many of the selected claims were settled, and how many were refused. */
    public record Result(int settled, int refused) {}

    private final BulkOpenService bulkOpen;
    private final ClaimService claimService;
    private final SettingService settings;
    private final SheetArchiveService archives;
    private final SheetService sheets;

    private final TransactionTemplate transactions;
    private final ApplicationEventPublisher events;

    public BulkSettleService(BulkOpenService bulkOpen, ClaimService claimService, SettingService settings,
                             SheetArchiveService archives, SheetService sheets,
                             PlatformTransactionManager transactionManager, ApplicationEventPublisher events) {
        this.transactions = new TransactionTemplate(transactionManager);
        this.events = events;
        this.sheets = sheets;
        this.bulkOpen = bulkOpen;
        this.claimService = claimService;
        this.settings = settings;
        this.archives = archives;
    }

    public Result settle(String sheetId, String user, Collection<Long> ids) {
        Set<Long> selected = Set.copyOf(ids);
        // a viewer's bulk action goes through with nothing done: every selected claim refused
        if (!settings.roleOf(sheetId, user).mayChange()) return new Result(0, selected.size());
        // on an archived sheet likewise
        if (archives.isArchived(sheetId)) return new Result(0, selected.size());
        if (selected.isEmpty()) return new Result(0, 0);
        Result result = transactions.execute(status -> {
            // the batch number, taken with the first claim settled (none while nothing has been)
            int[] batch = {0};
            IntSupplier batchNumber = () -> batch[0] != 0 ? batch[0] : sheets.nextSettleBatch(sheetId);
            int settled = 0;
            BigDecimal total = BigDecimal.ZERO;
            for (Claim c : bulkOpen.inListOrder(sheetId, selected)) {
                Claim saved;
                try {
                    saved = claimService.settleInBatch(sheetId, user, c.getId(), batchNumber);
                } catch (ResponseStatusException refused) {
                    // all or nothing: one refusal undoes the whole batch, and nothing is written
                    status.setRollbackOnly();
                    return new Result(0, selected.size());
                }
                batch[0] = saved.getSettleBatch();
                settled++;
                if (saved.getStatus() == ClaimStatus.SETTLED && saved.getSettledDue() != null) {
                    total = total.add(saved.getSettledDue());
                }
            }
            // a selected claim not on the sheet cannot be settled either
            if (settled < selected.size()) {
                status.setRollbackOnly();
                return new Result(0, selected.size());
            }
            events.publishEvent(new BatchSettled(sheetId, user, batch[0], settled, total));
            return new Result(settled, 0);
        });
        return result;
    }
}
