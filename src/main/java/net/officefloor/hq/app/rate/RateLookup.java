package net.officefloor.hq.app.rate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;

/**
 * A grade's rate on a sheet, falling back through its parent sheets: when the grade has no rate in
 * force on a date on the sheet, its parent's rate for that grade and date is used, then the parent's
 * parent, up to {@value #LEVELS} levels up; then, for a clone, the sheet it was cloned from (and
 * so on up that sheet's parents and source).
 */
@Service
public class RateLookup {

    /** How many levels of parent sheets a rate is looked up through. */
    public static final int LEVELS = 3;

    private final RateRepository rates;
    private final SheetRepository sheets;

    public RateLookup(RateRepository rates, SheetRepository sheets) {
        this.rates = rates;
        this.sheets = sheets;
    }

    /** The sheet and the sheets its rates fall back to, nearest first: the sheet and its parents, at
     *  most {@value #LEVELS} levels up, stopping at a sheet with no parent (or one not on the store);
     *  then, for a clone, the sheet it was cloned from with its parents and source, and so on. Each
     *  sheet is listed once (a loop is not followed round). */
    public List<String> chain(String sheetId) {
        List<String> chain = new ArrayList<>();
        String source = sheetId;
        while (source != null && !chain.contains(source)) {
            String id = source;
            int levels = 0;
            while (id != null && levels <= LEVELS && !chain.contains(id)) {
                chain.add(id);
                levels++;
                id = sheets.findById(id).map(Sheet::getParentId).orElse(null);
            }
            source = sheets.findById(source).map(Sheet::getClonedFrom).orElse(null);
        }
        return chain;
    }

    /** The grade's rate in force on the date: the sheet's own, else the nearest ancestor's in force
     *  then; none when no level has one in force. */
    public Optional<Rate> findInForce(String sheetId, String grade, LocalDate date) {
        return findInForce(sheetId, grade, date, null);
    }

    /** The grade's rate in force on the date for a claim with this added mark (null: any claim):
     *  forward-only rates saved after the claim was added are left out on every level. */
    public Optional<Rate> findInForce(String sheetId, String grade, LocalDate date, Long addedMark) {
        for (String id : chain(sheetId)) {
            Optional<Rate> rate = rates.findInForce(id, grade, date, addedMark);
            if (rate.isPresent()) {
                return rate;
            }
        }
        return Optional.empty();
    }

    /** The grade's rate on the date whether or not it has ended by then: the one in force (see
     *  {@link #findInForce}), else the nearest level's latest one; none when the date is before every
     *  rate the grade has on every level. */
    public Optional<Rate> findLatest(String sheetId, String grade, LocalDate date) {
        return findLatest(sheetId, grade, date, null);
    }

    /** As {@link #findLatest(String, String, LocalDate)} for a claim with this added mark (null: any claim). */
    public Optional<Rate> findLatest(String sheetId, String grade, LocalDate date, Long addedMark) {
        Optional<Rate> inForce = findInForce(sheetId, grade, date, addedMark);
        if (inForce.isPresent()) {
            return inForce;
        }
        for (String id : chain(sheetId)) {
            Optional<Rate> rate = rates.findLatest(id, grade, date, addedMark);
            if (rate.isPresent()) {
                return rate;
            }
        }
        return Optional.empty();
    }
}
