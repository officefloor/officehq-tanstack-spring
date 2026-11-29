package net.officefloor.hq.app.claims;

import java.util.Collection;
import java.util.Set;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetArchiveService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Voids the selected claims together. Each is voided in its own transaction, in list order — the people in the
 * order the list shows them, a person's claims newest first — exactly as the row's void does (with its CLAIM_VOIDED
 * and rollup lines), with the one reason chosen. A claim that cannot be voided (its status, a missing or unknown
 * reason, or not on the sheet) is left as it is and counted as refused; its refusal writes nothing.
 */
@Service
public class BulkVoidService {

    /** How many of the selected claims were voided, and how many were refused. */
    public record Result(int voided, int refused) {}

    private final BulkOpenService bulkOpen;
    private final ClaimService claimService;
    private final SettingService settings;
    private final SheetArchiveService archives;

    public BulkVoidService(BulkOpenService bulkOpen, ClaimService claimService, SettingService settings,
                           SheetArchiveService archives) {
        this.bulkOpen = bulkOpen;
        this.claimService = claimService;
        this.settings = settings;
        this.archives = archives;
    }

    public Result voidAll(String sheetId, String user, Collection<Long> ids, String reason) {
        Set<Long> selected = Set.copyOf(ids);
        // a viewer's bulk action goes through with nothing done: every selected claim refused
        if (!settings.roleOf(sheetId, user).mayChange()) return new Result(0, selected.size());
        // on an archived sheet likewise
        if (archives.isArchived(sheetId)) return new Result(0, selected.size());
        int voided = 0;
        for (Claim c : bulkOpen.inListOrder(sheetId, selected)) {
            try {
                claimService.voidClaim(sheetId, user, c.getId(), reason);
                voided++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return new Result(voided, selected.size() - voided);
    }
}
