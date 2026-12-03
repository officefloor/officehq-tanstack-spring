package net.officefloor.hq.app.voidreasons;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's void reasons. A blank reason is refused (400), one already on the list (409). While
 * the list is not empty, voiding a claim needs a reason from it ({@link #requireFor}).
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
    public List<VoidReasonView> views(String sheetId) {
        return reasons.findBySheetIdOrderByIdAsc(sheetId).stream().map(VoidReasonView::of).toList();
    }

    @Transactional
    public VoidReason add(String sheetId, String user, String reason) {
        String text = reason == null ? "" : reason.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a void reason cannot be blank");
        }
        // the sheet stays locked until this transaction ends, so the same reason added twice at
        // once is checked one after the other
        sheets.lock(sheetId);
        if (reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw alreadyListed();
        }
        VoidReason added;
        try {
            added = reasons.saveAndFlush(new VoidReason(sheetId, text));
        } catch (DataIntegrityViolationException raced) {
            throw alreadyListed();
        }
        audit.recordOnCommit("VOID_REASON_ADDED sheet=" + sheetId + " by=" + user + " reason=" + added.getReason());
        return added;
    }

    /**
     * The reason a void is given, checked against the sheet's list: null when the list is empty
     * (any reason given is then ignored); otherwise one not on the list, or none, is refused (400).
     */
    @Transactional(readOnly = true)
    public String requireFor(String sheetId, String reason) {
        if (!reasons.existsBySheetId(sheetId)) {
            return null;
        }
        String text = reason == null ? "" : reason.strip();
        if (text.isEmpty() || !reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "voiding a claim needs a reason from the sheet's list");
        }
        return text;
    }

    private static ResponseStatusException alreadyListed() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "reason already on the list");
    }
}
