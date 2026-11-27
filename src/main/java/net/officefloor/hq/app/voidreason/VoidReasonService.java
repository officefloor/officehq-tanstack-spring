package net.officefloor.hq.app.voidreason;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's void reasons. While the list is not empty, a claim is voided only with a reason chosen
 * from it; with the list empty a claim is voided without one.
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

    /** A sheet's void reasons, in the order they were added. */
    @Transactional(readOnly = true)
    public List<VoidReason> list(String sheetId) {
        return reasons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Add a reason (trimmed) to the sheet's list; a blank one or one already on the list is refused (409). */
    @Transactional
    public VoidReason add(String sheetId, String reason, String by) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a void reason cannot be blank");
        }
        sheets.load(sheetId);
        if (reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, text + " is already a void reason");
        }
        VoidReason saved = reasons.saveAndFlush(new VoidReason(sheetId, text));
        audit.change("VOID_REASON_ADDED", sheetId, by, "reason", text);
        return saved;
    }

    /**
     * The reason a claim is voided with: none while the sheet's list is empty (any reason given is
     * ignored); otherwise the given reason (trimmed), which must be on the list (409 when missing or not).
     */
    @Transactional(readOnly = true)
    public String requireForVoid(String sheetId, String reason) {
        if (!reasons.existsBySheetId(sheetId)) {
            return null;
        }
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "choose a reason to void the claim");
        }
        if (!reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, text + " is not a void reason on this sheet");
        }
        return text;
    }
}
