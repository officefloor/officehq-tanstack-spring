package net.officefloor.hq.app.dashboard;

import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingsService;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The steward's dashboard: how many of the sheet's claims are PENDING, how many in REVIEW, and how
 * many counting claims are overdue, over the sheet and all its descendants. Shown only to a user who is a steward (by role or delegation).
 */
@Service
public class DashboardService {

    /** The counts; all null when the user is not a steward. */
    public record Dashboard(Long pending, Long review, Long overdue) {
        static final Dashboard NONE = new Dashboard(null, null, null);
    }

    private final SettingsService settings;
    private final SheetRepository sheets;
    private final ClaimRepository claims;
    private final RollupService rollup;
    private final SheetService sheetService;

    public DashboardService(SettingsService settings, SheetRepository sheets, ClaimRepository claims,
            RollupService rollup, SheetService sheetService) {
        this.sheetService = sheetService;
        this.settings = settings;
        this.sheets = sheets;
        this.claims = claims;
        this.rollup = rollup;
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(String sheetId, String user) {
        if (sheets.findById(sheetId).isEmpty() || settings.roleOf(sheetId, user) != Role.STEWARD) {
            return Dashboard.NONE;
        }
        List<String> tree = new ArrayList<>();
        tree.add(sheetId);
        tree.addAll(sheetService.descendants(sheetId));
        long pending = 0;
        long review = 0;
        long overdue = 0;
        for (String id : tree) {
            List<Claim> sheetClaims = claims.findBySheetIdOrderByIdDesc(id);
            pending += sheetClaims.stream().filter(c -> c.getStatus() == ClaimStatus.PENDING).count();
            review += sheetClaims.stream().filter(c -> c.getStatus() == ClaimStatus.REVIEW).count();
            overdue += rollup.overdueCount(id);
        }
        return new Dashboard(pending, review, overdue);
    }
}
