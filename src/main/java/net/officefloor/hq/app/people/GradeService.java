package net.officefloor.hq.app.people;

import java.util.Set;
import java.util.stream.Collectors;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's grades and which of them are retired. */
@Service
public class GradeService {

    private final GradeRetiredRepository retired;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;

    public GradeService(GradeRetiredRepository retired, SheetService sheets, ApplicationEventPublisher events) {
        this.retired = retired;
        this.sheets = sheets;
        this.events = events;
    }

    /** The sheet's retired grades. */
    @Transactional(readOnly = true)
    public Set<Grade> retired(String sheetId) {
        return retired.findBySheetId(sheetId).stream().map(GradeRetired::getGrade).collect(Collectors.toSet());
    }

    /** Retire a grade; refused (409, nothing written) when it is already retired. */
    @Transactional
    public GradeRetired retire(String sheetId, String user, Grade grade) {
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        if (retired.existsBySheetIdAndGrade(sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that grade is already retired");
        }
        GradeRetired saved = retired.saveAndFlush(new GradeRetired(sheetId, grade));
        events.publishEvent(GradeChanged.retired(user, saved));
        return saved;
    }
}
