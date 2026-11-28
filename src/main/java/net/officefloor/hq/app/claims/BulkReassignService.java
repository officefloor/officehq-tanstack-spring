package net.officefloor.hq.app.claims;

import java.util.Collection;
import java.util.Set;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetArchiveService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Moves the selected claims to one person together. Each is moved in its own transaction, in list order — the people
 * in the order the list shows them, a person's claims newest first — by exactly the rules of moving one claim (who may,
 * which statuses, closed periods, retirement), each writing its CLAIM_REASSIGNED and rollup lines. A claim that cannot
 * be moved is left as it is and counted as refused, and its refusal writes nothing.
 */
@Service
public class BulkReassignService {

    /** How many of the selected claims were moved, and how many were refused. */
    public record Result(int reassigned, int refused) {}

    private final BulkOpenService bulkOpen;
    private final ClaimService claimService;
    private final SettingService settings;
    private final SheetArchiveService archives;

    public BulkReassignService(BulkOpenService bulkOpen, ClaimService claimService, SettingService settings,
                               SheetArchiveService archives) {
        this.bulkOpen = bulkOpen;
        this.claimService = claimService;
        this.settings = settings;
        this.archives = archives;
    }

    public Result reassign(String sheetId, String user, Collection<Long> ids, long toPersonId) {
        Set<Long> selected = Set.copyOf(ids);
        // a viewer's bulk action goes through with nothing done: every selected claim refused
        if (!settings.roleOf(sheetId, user).mayChange()) return new Result(0, selected.size());
        // on an archived sheet likewise
        if (archives.isArchived(sheetId)) return new Result(0, selected.size());
        int moved = 0;
        for (Claim c : bulkOpen.inListOrder(sheetId, selected)) {
            try {
                claimService.reassign(sheetId, user, c.getId(), toPersonId, true);
                moved++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return new Result(moved, selected.size() - moved);
    }
}
