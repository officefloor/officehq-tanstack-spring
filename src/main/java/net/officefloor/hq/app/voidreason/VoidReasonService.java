package net.officefloor.hq.app.voidreason;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's void reasons, each (trimmed) at most once. While the list is not empty, a claim
 * is voided only with a reason on it (see {@link #requireReason}).
 */
@Service
public class VoidReasonService {

    private final VoidReasonRepository reasons;
    private final SheetService sheets;
    private final Audit audit;

    public VoidReasonService(VoidReasonRepository reasons, SheetService sheets, Audit audit) {
        this.reasons = reasons;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<VoidReason> list(String sheetId) {
        sheets.get(sheetId);
        return reasons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Adds a reason (trimmed); one already on the list is refused. */
    @Transactional
    public VoidReason add(String sheetId, String user, String reason) {
        sheets.lock(sheetId);
        String text = reason.strip();
        if (reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new DuplicateVoidReasonException(text + " is already a void reason");
        }
        VoidReason saved = reasons.saveAndFlush(new VoidReason(sheetId, text));
        audit.recordOnCommit("VOID_REASON_ADDED sheet=" + sheetId + " by=" + user.strip() + " reason=" + text);
        return saved;
    }

    /**
     * The reason a void is given, trimmed (none when blank): refused while the sheet's list is not
     * empty and the reason is missing or not on it, and when the list is empty and one is given.
     */
    @Transactional(readOnly = true)
    public String requireReason(String sheetId, String reason) {
        String text = reason == null || reason.isBlank() ? null : reason.strip();
        if (text == null) {
            if (reasons.existsBySheetId(sheetId)) {
                throw new VoidReasonException("A void needs a reason from the sheet's list");
            }
            return null;
        }
        if (!reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new VoidReasonException(text + " is not one of the sheet's void reasons");
        }
        return text;
    }
}
