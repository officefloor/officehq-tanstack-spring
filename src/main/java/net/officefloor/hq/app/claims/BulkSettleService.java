package net.officefloor.hq.app.claims;

import java.util.Collection;
import java.util.Set;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetArchiveService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Settles the selected claims together. Each is settled in its own transaction, in list order — the people in the
 * order the list shows them, a person's claims newest first — by exactly the rules of settling one claim. A claim
 * that goes to PENDING counts as settled; a claim that cannot be settled is left as it is and counted as refused,
 * and its refusal writes nothing.
 */
@Service
public class BulkSettleService {

    /** How many of the selected claims were settled, and how many were refused. */
    public record Result(int settled, int refused) {}

    private final BulkOpenService bulkOpen;
    private final ClaimService claimService;
    private final SettingService settings;
    private final SheetArchiveService archives;

    public BulkSettleService(BulkOpenService bulkOpen, ClaimService claimService, SettingService settings, SheetArchiveService archives) {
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
        int settled = 0;
        for (Claim c : bulkOpen.inListOrder(sheetId, selected)) {
            try {
                claimService.changeStatus(sheetId, user, c.getId(), ClaimStatus.SETTLED);
                settled++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return new Result(settled, selected.size() - settled);
    }
}
