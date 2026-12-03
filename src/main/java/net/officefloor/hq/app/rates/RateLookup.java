package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.asof.AsOfFilter;
import net.officefloor.hq.app.sheet.SheetParents;
import org.springframework.stereotype.Component;

/**
 * The rate in force for a grade on a date on a sheet: the sheet's own, else (when it has none in
 * force then) its parent's for that grade and date, then the parent's parent's, up to
 * {@link SheetParents#LEVELS} levels up. A sheet shown as of a date takes its ancestors' rates as
 * they stood at the end of that date.
 */
@Component
public class RateLookup {

    private final RateRepository rates;
    private final RateChangeRepository changes;
    private final SheetParents parents;

    public RateLookup(RateRepository rates, RateChangeRepository changes, SheetParents parents) {
        this.rates = rates;
        this.changes = changes;
        this.parents = parents;
    }

    /** The grade's rate (a percent) in force on the date on the sheet, or from its ancestors. */
    public Optional<BigDecimal> inForce(String sheetId, String grade, LocalDate date) {
        Optional<BigDecimal> own = rates.findInForce(sheetId, grade, date).map(Rate::getRate);
        if (own.isPresent()) {
            return own;
        }
        LocalDate asOf = AsOfFilter.currentDay();
        for (String up : parents.ancestors(sheetId)) {
            Optional<BigDecimal> found = asOf == null
                    ? rates.findInForce(up, grade, date).map(Rate::getRate)
                    : RateChangeRepository.inForce(changes.findBySheetIdOrderByIdAsc(up), asOf, grade, date);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /**
     * The rates of each of the sheet's ancestors, nearest first, as they stand now — or, for a
     * sheet shown as of a date, as they stood at the end of that date.
     */
    public List<List<RateView>> ancestorRates(String sheetId) {
        LocalDate asOf = AsOfFilter.currentDay();
        return parents.ancestors(sheetId).stream()
                .map(up -> asOf == null
                        ? rates.findBySheetIdOrderByGradeAsc(up).stream().map(RateView::of).toList()
                        : standing(changes.findBySheetIdOrderByIdAsc(up), asOf))
                .toList();
    }

    /** Of the sets made by the end of the day, the last for each grade and from-date. */
    private static List<RateView> standing(List<RateChange> sets, LocalDate day) {
        java.util.Map<String, RateChange> last = new java.util.LinkedHashMap<>();
        java.util.Map<String, Integer> count = new java.util.HashMap<>();
        for (RateChange set : sets) {
            if (set.madeBy(day)) {
                last.put(set.getGrade() + "|" + set.getFrom(), set);
                count.merge(set.getGrade() + "|" + set.getFrom(), 1, Integer::sum);
            }
        }
        return last.values().stream()
                .sorted(java.util.Comparator.comparing(RateChange::getGrade))
                .map(r -> new RateView(r.getGrade(), r.getRate().toPlainString(),
                        r.getFrom() == null ? null : r.getFrom().toString(),
                        r.getTo() == null ? null : r.getTo().toString(),
                        count.get(r.getGrade() + "|" + r.getFrom())))
                .toList();
    }

    /** The rate sets of each of the sheet's ancestors, nearest first, for working out a past day. */
    public List<List<RateChange>> ancestorChanges(String sheetId) {
        return parents.ancestors(sheetId).stream().map(changes::findBySheetIdOrderByIdAsc).toList();
    }

    /**
     * The grade's rate in force on {@code date} as the rates stood at the end of {@code day}: the
     * sheet's own sets, else each ancestor's in turn.
     */
    public static Optional<BigDecimal> inForce(List<RateChange> own, List<List<RateChange>> ancestors, LocalDate day,
            String grade, LocalDate date) {
        Optional<BigDecimal> found = RateChangeRepository.inForce(own, day, grade, date);
        for (int i = 0; found.isEmpty() && i < ancestors.size(); i++) {
            found = RateChangeRepository.inForce(ancestors.get(i), day, grade, date);
        }
        return found;
    }
}
