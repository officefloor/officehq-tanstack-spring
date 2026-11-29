package net.officefloor.hq.app.claims;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetArchiveService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Re-dates the selected claims together. Each is re-dated in its own transaction, in list order — the people in the
 * order the list shows them, a person's claims newest first — by exactly the rules of re-dating one claim (who may,
 * which statuses, closed periods, retirement), each writing its CLAIM_REDATED line. A claim that cannot be re-dated is
 * left as it is and counted as refused, and its refusal writes nothing.
 */
@Service
public class BulkRedateService {

    /** How many of the selected claims were re-dated, and how many were refused. */
    public record Result(int redated, int refused) {}

    private final BulkOpenService bulkOpen;
    private final ClaimService claimService;
    private final SettingService settings;
    private final SheetArchiveService archives;

    public BulkRedateService(BulkOpenService bulkOpen, ClaimService claimService, SettingService settings,
                             SheetArchiveService archives) {
        this.bulkOpen = bulkOpen;
        this.claimService = claimService;
        this.settings = settings;
        this.archives = archives;
    }

    public Result redate(String sheetId, String user, Collection<Long> ids, LocalDate on) {
        Set<Long> selected = Set.copyOf(ids);
        // a viewer's bulk action goes through with nothing done: every selected claim refused
        if (!settings.roleOf(sheetId, user).mayChange()) return new Result(0, selected.size());
        // on an archived sheet likewise
        if (archives.isArchived(sheetId)) return new Result(0, selected.size());
        int redated = 0;
        for (Claim c : bulkOpen.inListOrder(sheetId, selected)) {
            try {
                claimService.redate(sheetId, user, c.getId(), on);
                redated++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return new Result(redated, selected.size() - redated);
    }
}
