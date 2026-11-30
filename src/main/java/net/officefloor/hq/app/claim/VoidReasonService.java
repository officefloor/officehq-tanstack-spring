package net.officefloor.hq.app.claim;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VoidReasonService {

    private final VoidReasonRepository reasons;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;

    public VoidReasonService(VoidReasonRepository reasons, SheetService sheets, ViewerGuard viewers, Audit audit) {
        this.reasons = reasons;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's void reasons, in the order they were added. */
    @Transactional(readOnly = true)
    public List<String> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return reasons.findBySheetIdOrderByIdAsc(sheetId).stream().map(VoidReason::getReason).toList();
    }

    /** Add a reason (trimmed) to the list; a blank one or one already on the list is refused. */
    @Transactional
    public String add(String sheetId, String user, String reason) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String r = reason == null ? "" : reason.trim();
        if (r.isEmpty()) {
            throw new InvalidVoidReasonException("A void reason cannot be blank");
        }
        if (reasons.existsBySheetIdAndReason(sheetId, r)) {
            throw new InvalidVoidReasonException(r + " is already a void reason");
        }
        try {
            reasons.saveAndFlush(new VoidReason(sheetId, r));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidVoidReasonException(r + " is already a void reason");
        }
        audit.change("VOID_REASON_ADDED", sheetId, user, "reason=" + r);
        return r;
    }
}
