package net.officefloor.hq.app.voidreason;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class VoidReasonService {

    private final VoidReasonRepository reasons;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public VoidReasonService(VoidReasonRepository reasons, SheetService sheets, EntityManager entityManager,
            ApplicationEventPublisher events) {
        this.reasons = reasons;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** The sheet's void reasons, in the order they were added. */
    @Transactional(readOnly = true)
    public List<VoidReason> list(String sheetId) {
        sheets.get(sheetId);
        return reasons.findBySheetIdOrderByIdAsc(sheetId);
    }

    /** Add a void reason (trimmed) to the sheet; a blank one, or one already on its list, is refused. */
    @Transactional
    public VoidReason add(String sheetId, String reason, String user) {
        String text = reason == null ? "" : reason.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A void reason cannot be blank");
        }
        // Lock the sheet so the same reason added twice at once cannot both pass the check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That reason is already on the list");
        }
        VoidReason saved = reasons.saveAndFlush(new VoidReason(sheetId, text));
        events.publishEvent(new AuditEvent("VOID_REASON_ADDED", sheetId, user.strip(), "reason=" + text));
        return saved;
    }

    /**
     * The reason a void of a claim on the sheet is given, checked against the sheet's list: while the
     * list is not empty a reason from it is needed; while it is empty no reason may be given.
     * Answers the reason (trimmed), or null when none is given (and none is needed).
     */
    @Transactional(readOnly = true)
    public String requireValid(String sheetId, String reason) {
        String text = reason == null || reason.isBlank() ? null : reason.strip();
        if (text == null) {
            if (reasons.existsBySheetId(sheetId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A void needs a reason from the sheet's list");
            }
            return null;
        }
        if (!reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That reason is not on the sheet's list");
        }
        return text;
    }
}
