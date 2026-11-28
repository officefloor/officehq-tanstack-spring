package net.officefloor.hq.app.claims;

import java.util.List;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's list of void reasons. While it is not empty, voiding a claim needs one of them. */
@Service
public class VoidReasonService {

    private final VoidReasonRepository reasons;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;

    public VoidReasonService(VoidReasonRepository reasons, SheetService sheets, ApplicationEventPublisher events) {
        this.reasons = reasons;
        this.sheets = sheets;
        this.events = events;
    }

    /** The sheet's void reasons, in the order they were added. */
    @Transactional(readOnly = true)
    public List<String> list(String sheetId) {
        return reasons.findBySheetIdOrderByIdAsc(sheetId).stream().map(VoidReason::getReason).toList();
    }

    /** Add a void reason (trimmed); refused (400, nothing written) when blank, (409) when already on the list. */
    @Transactional
    public VoidReason add(String sheetId, String user, String reason) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a void reason cannot be blank");
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        if (reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that void reason is already on the list");
        }
        VoidReason saved = reasons.saveAndFlush(new VoidReason(sheetId, text));
        events.publishEvent(VoidReasonChanged.added(user, saved));
        return saved;
    }

    /** The reason a claim is voided with: null while the sheet's list is empty (none needed, any given is left out);
     *  otherwise {@code reason} (trimmed), refused (400, nothing written) when it is not on the list. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String required(String sheetId, String reason) {
        if (!reasons.existsBySheetId(sheetId)) return null;
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty() || !reasons.existsBySheetIdAndReason(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose a reason from the sheet's void reasons");
        }
        return text;
    }
}
