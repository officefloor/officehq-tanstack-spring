package net.officefloor.hq.app.voidreason;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** A sheet's list of void reasons, and the rule that a void needs one while the list is not empty. */
@Service
public class VoidReasonService {

    private final VoidReasonRepository reasons;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;

    public VoidReasonService(VoidReasonRepository reasons, SheetService sheets, SheetRepository sheetRows,
            Audit audit) {
        this.reasons = reasons;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The sheet's void reasons, in the order they were added. */
    @Transactional
    public List<VoidReason> list(String sheetId, String user) {
        sheets.load(sheetId, user);
        return reasons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Add a void reason (trimmed); refused (422) when blank, (409) when already on the list. */
    @Transactional
    public VoidReason add(String sheetId, String user, String reason) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A void reason needs some text.");
        }
        if (text.length() > 200) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The void reason is too long.");
        }
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        if (reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That reason is already on the list.");
        }
        VoidReason saved;
        try {
            saved = reasons.saveAndFlush(new VoidReason(sheetId, text));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That reason is already on the list.");
        }
        audit.change("VOID_REASON_ADDED", sheetId, user, "reason=" + saved.getReason());
        return saved;
    }

    /**
     * The reason a void is made with (trimmed; null when none is given): while the sheet's list is not
     * empty one from it is needed (422 when missing, 409 when not on the list); a reason given while the
     * list is empty is refused (409).
     */
    public String requireReason(String sheetId, String reason) {
        String text = reason == null || reason.isBlank() ? null : reason.trim();
        if (text == null) {
            if (reasons.existsBySheetId(sheetId)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Choose a reason from the list to void a claim.");
            }
            return null;
        }
        if (!reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That reason is not on the sheet's list.");
        }
        return text;
    }
}
