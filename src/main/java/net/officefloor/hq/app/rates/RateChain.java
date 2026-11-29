package net.officefloor.hq.app.rates;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.people.Grade;
import net.officefloor.hq.app.settings.SheetParentRepository;
import org.springframework.stereotype.Component;

/** A sheet's rates with those it falls back on: when a grade has no rate in force on a date on the sheet, its parent
 *  sheet's rate for that grade and date is used, then the parent's parent, up to {@link #LEVELS} levels up. */
@Component
public class RateChain {

    /** How many parent levels a sheet falls back on for a rate. */
    public static final int LEVELS = 3;

    private final RateRepository rates;
    private final SheetParentRepository parents;

    public RateChain(RateRepository rates, SheetParentRepository parents) {
        this.rates = rates;
        this.parents = parents;
    }

    /** The sheet itself, then its ancestors up to {@link #LEVELS} levels up (stopping at a repeat). */
    public List<String> chain(String sheetId) {
        List<String> chain = new ArrayList<>();
        chain.add(sheetId);
        String at = sheetId;
        for (int i = 0; i < LEVELS; i++) {
            Optional<String> parent = parents.parentOf(at);
            if (parent.isEmpty() || chain.contains(parent.get())) break;
            at = parent.get();
            chain.add(at);
        }
        return chain;
    }

    /** The grade's rate in force on {@code on}: the sheet's own, else the nearest ancestor's (up to three levels up). */
    public Optional<Rate> inForce(String sheetId, Grade grade, LocalDate on) {
        return inForce(sheetId, grade, on, Long.MAX_VALUE);
    }

    /** {@link #inForce} for a claim added at {@code addedSeq}: a forward-only rate saved after it is passed over. */
    public Optional<Rate> inForce(String sheetId, Grade grade, LocalDate on, long addedSeq) {
        for (String s : chain(sheetId)) {
            Optional<Rate> r = rates.inForce(s, grade, on, addedSeq);
            if (r.isPresent()) return r;
        }
        return Optional.empty();
    }
}
