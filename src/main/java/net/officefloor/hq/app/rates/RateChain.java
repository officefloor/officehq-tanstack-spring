package net.officefloor.hq.app.rates;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.people.Grade;
import net.officefloor.hq.app.settings.SheetParentRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** A sheet's rates with those it falls back on: when a grade has no rate in force on a date on the sheet, its parent
 *  sheet's rate for that grade and date is used, then the parent's parent, up to {@link #LEVELS} levels up. When none
 *  of those has one, a cloned sheet falls back on the sheet it was cloned from, in the same way (that sheet, its
 *  parents, then its own source, and so on). */
@Component
public class RateChain {

    /** How many parent levels a sheet falls back on for a rate. */
    public static final int LEVELS = 3;

    private final RateRepository rates;
    private final SheetParentRepository parents;

    private final JdbcTemplate jdbc;

    public RateChain(RateRepository rates, SheetParentRepository parents, JdbcTemplate jdbc) {
        this.rates = rates;
        this.parents = parents;
        this.jdbc = jdbc;
    }

    /** The sheet itself, then its ancestors up to {@link #LEVELS} levels up, then (for a clone) the same for the sheet
     *  it was cloned from, and so on; each sheet once. */
    public List<String> chain(String sheetId) {
        List<String> chain = new ArrayList<>();
        for (Optional<String> from = Optional.of(sheetId); from.isPresent() && !chain.contains(from.get());
             from = sourceOf(from.get())) {
            String at = from.get();
            chain.add(at);
            for (int i = 0; i < LEVELS; i++) {
                Optional<String> parent = parents.parentOf(at);
                if (parent.isEmpty() || chain.contains(parent.get())) break;
                at = parent.get();
                chain.add(at);
            }
        }
        return chain;
    }

    /** The sheet the given one was cloned from; empty when it is not a clone. */
    private Optional<String> sourceOf(String sheetId) {
        return jdbc.queryForList("select source_id from sheet_source where clone_id = ?", String.class, sheetId)
                .stream().findFirst();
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
