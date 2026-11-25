package net.officefloor.hq.app.claim;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.period.ClosedPeriodException;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.role.PermissionDeniedException;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;

/**
 * Re-dates a selection of claims to one date together. Each is re-dated one at a time, in its own
 * transaction, in list order (people in the order the sheet lists them, newest claim first within a
 * person), by exactly the rules of re-dating one claim; a claim that cannot be re-dated (not a
 * steward's re-date, not OPEN or PENDING, in a closed period, after its person's retirement, or not
 * on the sheet) is left as it is and counted as refused.
 */
@Service
public class BulkRedateService {

    /** How many of the selected claims were re-dated, and how many refused. */
    public record Result(int redated, int refused) {}

    private final ClaimService claimService;
    private final BulkOpenService bulkOpen;
    private final RoleService roles;
    private final SheetService sheets;

    public BulkRedateService(ClaimService claimService, BulkOpenService bulkOpen, RoleService roles, SheetService sheets) {
        this.sheets = sheets;
        this.claimService = claimService;
        this.bulkOpen = bulkOpen;
        this.roles = roles;
    }

    /** Re-dates the selected claims to {@code date}, or to the sheet's today when it is null. */
    public Result redate(String sheetId, String user, Collection<Long> ids, LocalDate date) {
        Set<Long> selected = Set.copyOf(ids);
        if (roles.isReadOnlyFor(sheetId, user)) {
            // a viewer, or anyone on an archived sheet, changes nothing: every one refused
            return new Result(0, selected.size());
        }
        LocalDate to = date != null ? date : sheets.today(sheetId); // blank: the sheet's today
        List<Long> ordered = bulkOpen.inListOrder(sheetId, selected);
        int redated = 0;
        int refused = selected.size() - ordered.size(); // selected ids not on this sheet
        for (Long id : ordered) {
            try {
                claimService.redate(sheetId, user, id, to);
                redated++;
            } catch (RedateException | ApprovalException | ClosedPeriodException | ClaimNotFoundException
                     | PersonNotFoundException | PermissionDeniedException e) {
                refused++;
            }
        }
        return new Result(redated, refused);
    }
}
