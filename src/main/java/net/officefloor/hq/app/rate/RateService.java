package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's rates for each grade, each in force from its from-date. */
@Service
public class RateService {

    /** Orders rates by from-date, a rate with none (from the start) first. */
    static final Comparator<Rate> BY_FROM = Comparator.comparing(Rate::getFromDate,
            Comparator.nullsFirst(Comparator.naturalOrder()));

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;
    private final RateChain chain;
    private final RateVersionRepository versions;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup, RateChain chain,
            RateVersionRepository versions) {
        this.versions = versions;
        this.chain = chain;
        this.rollup = rollup;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        return rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId).stream()
                .sorted(Comparator.comparing(Rate::getGrade).thenComparing(BY_FROM))
                .toList();
    }

    /** The grade's rate in force on a day: the one with the latest from-date on or before it,
     *  unless that one's to-date is before the day (then none); with none, the parent sheet's (and
     *  so on up, see {@link RateChain}). */
    @Transactional(readOnly = true)
    public Optional<Rate> inForce(String sheetId, String grade, LocalDate day) {
        return RateChain.inForce(chain.of(sheetId), grade, day);
    }

    /** The grade's rate in force on a day among the given rates (see {@link #inForce(String, String, LocalDate)}). */
    public static Optional<Rate> inForce(List<Rate> sheetRates, String grade, LocalDate day) {
        return sheetRates.stream()
                .filter(r -> r.getGrade().equals(grade) && r.appliesOn(day))
                .max(BY_FROM)
                .filter(r -> !r.endedBy(day));
    }

    /** Set the grade's rate from a from-date (null: from the start) through an optional to-date,
     *  replacing one already there as a new version (the value it replaces is kept as an older
     *  version). A to-date before the from-date is refused. */
    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rate cannot end before it starts");
        }
        sheets.requireWriter(sheetId, user);
        sheets.load(sheetId, user);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal value = pct.setScale(2, RoundingMode.UNNECESSARY);
        Optional<Rate> existing = from == null
                ? rates.findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFromDate(sheetId, grade, from);
        Rate rate = existing
                .map(r -> {
                    versions.save(new RateVersion(r.getId(), r.getVersion(), r.getRate(), r.getToDate()));
                    r.setVersion(r.getVersion() + 1);
                    r.setRate(value);
                    r.setToDate(to);
                    return r;
                })
                .orElseGet(() -> new Rate(sheetId, grade, from, to, value));
        Rate saved = rates.saveAndFlush(rate);
        audit.recordOnCommit("RATE_SET sheet=" + sheetId + " by=" + user
                + " grade=" + grade + " rate=" + value.toPlainString()
                + (from != null ? " from=" + from : "")
                + (to != null ? " to=" + to : ""));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }
}
