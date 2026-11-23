package net.officefloor.hq.app.voidreason;

import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The list of void reasons on each sheet. */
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
        return reasons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Add a reason (trimmed) to the sheet's list; a blank one or one already on the list is
     *  refused. Audited as VOID_REASON_ADDED. */
    @Transactional
    public VoidReason add(String sheetId, String user, String reason) {
        sheets.lock(sheetId, user);
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A void reason cannot be blank");
        }
        if (reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That void reason is already on the list");
        }
        VoidReason saved = reasons.saveAndFlush(new VoidReason(sheetId, text));
        audit.recordOnCommit("VOID_REASON_ADDED sheet=" + sheetId + " by=" + user + " reason=" + text);
        return saved;
    }

    /** The reason a void is given, checked against the sheet's list: while the list is not empty
     *  the reason must be on it (else refused, 409); while it is empty, none is needed. Returns the
     *  reason to keep on the claim, or null. */
    @Transactional(readOnly = true)
    public String requireForVoid(String sheetId, String reason) {
        String text = reason == null || reason.isBlank() ? null : reason.trim();
        if (!reasons.existsBySheetId(sheetId)) {
            return text == null ? null : refuse("This sheet has no void reasons");
        }
        if (text == null) {
            return refuse("Choose a void reason from the sheet's list");
        }
        if (!reasons.existsBySheetIdAndReason(sheetId, text)) {
            return refuse("That void reason is not on the sheet's list");
        }
        return text;
    }

    private static String refuse(String message) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
