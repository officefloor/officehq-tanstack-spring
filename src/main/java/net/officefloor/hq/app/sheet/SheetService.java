package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import net.officefloor.hq.app.person.Grade;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final GradeTermsRepository gradeTerms;

    public SheetService(SheetRepository sheets, GradeTermsRepository gradeTerms) {
        this.sheets = sheets;
        this.gradeTerms = gradeTerms;
    }

    /** Loads the sheet with this id, starting an empty one if it was never loaded before. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> {
            try {
                return sheets.saveAndFlush(new Sheet(id, user));
            } catch (DataIntegrityViolationException raced) {
                return sheets.findById(id).orElseThrow(() -> raced);
            }
        });
    }

    /**
     * The sheet's today. Every date-dependent decision and default date in the app uses this,
     * never the real clock.
     */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return sheets.findById(id).map(Sheet::getToday).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's floor: the least a claim's live due can be. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String id) {
        return sheets.findById(id).map(Sheet::getFloor).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's cap: the most a person's due-total can be; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal cap(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getCap();
    }

    /** The sheet's terms: how many days after its date a claim is due by. */
    @Transactional(readOnly = true)
    public int terms(String id) {
        return sheets.findById(id).map(Sheet::getTerms).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The terms in force for the grade: its own terms when set, else the sheet's terms. */
    @Transactional(readOnly = true)
    public int terms(String id, Grade grade) {
        int sheetTerms = terms(id);
        return grade == null ? sheetTerms
                : gradeTerms.findBySheetIdAndGrade(id, grade).map(GradeTerms::getTerms).orElse(sheetTerms);
    }

    /** The terms in force for every grade: its own terms when set, else the sheet's terms. */
    @Transactional(readOnly = true)
    public Map<Grade, Integer> termsByGrade(String id) {
        int sheetTerms = terms(id);
        Map<Grade, Integer> out = new EnumMap<>(Grade.class);
        for (Grade g : Grade.values()) {
            out.put(g, sheetTerms);
        }
        for (GradeTerms t : gradeTerms.findBySheetId(id)) {
            out.put(t.getGrade(), t.getTerms());
        }
        return out;
    }

    /** Sets the grade's own terms on the sheet. */
    @Transactional
    public void setTerms(String id, Grade grade, int terms) {
        sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
        GradeTerms t = gradeTerms.findBySheetIdAndGrade(id, grade).orElse(null);
        if (t == null) {
            gradeTerms.saveAndFlush(new GradeTerms(id, grade, terms));
        } else {
            t.setTerms(terms);
            gradeTerms.flush();
        }
    }

    /** The sheet's late percent: charged on an overdue claim's figure for every full 30 days overdue. */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String id) {
        return sheets.findById(id).map(Sheet::getLatePct).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's policy date in force: the one set, else the sheet's today. */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String id) {
        return sheets.findById(id).map(Sheet::policyDateInForce).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /**
     * Gives out the sheet's next claim number: 1, 2, ... with no gaps and never reused. The sheet's
     * row stays locked until the calling transaction ends, so claims opened at once get different
     * numbers.
     */
    @Transactional
    public int nextClaimNumber(String id) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        return sheet.nextClaimNumber();
    }

    /** Whether a claim opened now is numbered within its period (the setting is a date and today is on or after it). */
    @Transactional(readOnly = true)
    public boolean numbersByPeriod(String id) {
        return sheets.findById(id).map(Sheet::numbersByPeriod).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Locks the sheet's row until the calling transaction ends; refuses an unknown sheet. */
    @Transactional
    public void lock(String id) {
        sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Changes the sheet's today. */
    @Transactional
    public Sheet setToday(String id, LocalDate today) {
        Sheet sheet = sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
        sheet.setToday(today);
        return sheet;
    }
}
