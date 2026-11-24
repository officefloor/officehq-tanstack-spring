package net.officefloor.hq.app.voidreason;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's void reasons, and checking the reason a claim is voided with. */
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

    @Transactional
    public List<VoidReason> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return reasons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Adds a reason (trimmed); refused (400) when blank and (409) when already on the list. */
    @Transactional
    public VoidReason add(String sheetId, String user, String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a void reason is required");
        }
        // Holds the sheet row, so two users adding the same reason cannot both pass the check.
        sheets.lock(sheetId, user);
        if (reasons.existsBySheetIdAndReason(sheetId, r)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that reason is already on the list");
        }
        VoidReason saved;
        try {
            saved = reasons.saveAndFlush(new VoidReason(sheetId, r));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "reason added meanwhile; try again");
        }
        audit.recordChange("VOID_REASON_ADDED sheet=" + sheetId + " by=" + user + " reason=" + saved.getReason());
        return saved;
    }

    /** The reason a claim is voided with (trimmed; null when none given): while the sheet's list is
     *  not empty one from it is required, and a reason given must be on the list (409 otherwise). */
    public String requireVoidReason(String sheetId, String reason) {
        String r = reason == null || reason.isBlank() ? null : reason.trim();
        if (r == null) {
            if (reasons.existsBySheetId(sheetId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a void needs a reason from the sheet's list");
            }
            return null;
        }
        if (!reasons.existsBySheetIdAndReason(sheetId, r)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that reason is not on the sheet's list");
        }
        return r;
    }
}
