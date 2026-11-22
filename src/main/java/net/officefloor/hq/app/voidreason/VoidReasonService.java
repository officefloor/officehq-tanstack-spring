package net.officefloor.hq.app.voidreason;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's void reasons: while the list is not empty, a void names one of them. */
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

    /** The sheet's void reasons, in the order they were added. */
    @Transactional(readOnly = true)
    public List<String> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return reasons.findBySheetIdOrderByIdAsc(sheet).stream().map(VoidReason::getReason).toList();
    }

    /** Adds a reason (spaces around it removed) to the sheet's list, writing VOID_REASON_ADDED; a blank or listed one is refused. */
    @Transactional
    public VoidReason add(String sheet, String user, String reason) {
        sheets.today(sheet); // refuses an unknown sheet
        String r = reason == null ? "" : reason.strip();
        if (r.isEmpty()) {
            throw new VoidReasonRefusedException("A void reason may not be blank");
        }
        if (reasons.existsBySheetIdAndReason(sheet, r)) {
            throw new VoidReasonRefusedException(r + " is already a void reason");
        }
        VoidReason saved = reasons.saveAndFlush(new VoidReason(sheet, r));
        audit.recordOnCommit("VOID_REASON_ADDED sheet=" + sheet + " by=" + user.strip() + " reason=" + r);
        return saved;
    }

    /**
     * The reason a void on the sheet is given, as kept: null when none is given and the list is
     * empty; refused when the list is not empty and the reason is missing or not on it.
     */
    @Transactional(readOnly = true)
    public String requireReason(String sheet, String reason) {
        String r = reason == null ? "" : reason.strip();
        if (r.isEmpty()) {
            if (reasons.existsBySheetId(sheet)) {
                throw new VoidReasonRefusedException("Choose a reason to void the claim");
            }
            return null;
        }
        if (!reasons.existsBySheetIdAndReason(sheet, r)) {
            throw new VoidReasonRefusedException(r + " is not a void reason on this sheet");
        }
        return r;
    }
}
