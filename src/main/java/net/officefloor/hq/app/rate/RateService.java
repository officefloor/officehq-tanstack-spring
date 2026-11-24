package net.officefloor.hq.app.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.role.Role;
import net.officefloor.hq.app.role.RoleService;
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
    private final RoleService roles;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup, RateChain chain,
            RateVersionRepository versions, RoleService roles) {
        this.roles = roles;
        this.versions = versions;
        this.chain = chain;
        this.rollup = rollup;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        return chain.withOlder(rates.findBySheetIdOrderByGradeAscFromDateAsc(sheetId)).stream()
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

    /** The grade's rate that applies to a claim (on its date): as {@link #inForce(String, String,
     *  LocalDate)}, among the rates as they apply to the claim (see {@link Rate#forClaim}). */
    @Transactional(readOnly = true)
    public Optional<Rate> forClaim(String sheetId, String grade, Claim claim) {
        return RateChain.forClaim(chain.of(sheetId), grade, claim);
    }

    /** The grade's rate in force on a day among the given rates (see {@link #inForce(String, String, LocalDate)}). */
    public static Optional<Rate> inForce(List<Rate> sheetRates, String grade, LocalDate day) {
        return inForce(sheetRates.stream(), grade, day);
    }

    /** The grade's rate that applies to a claim among the given rates: forward-only rates saved
     *  after the claim was added are left out (or replaced by an older version that applies). */
    public static Optional<Rate> forClaim(List<Rate> sheetRates, String grade, Claim claim) {
        return inForce(sheetRates.stream()
                .filter(r -> r.getGrade().equals(grade))
                .flatMap(r -> r.forClaim(claim.getAddedStamp()).stream()), grade, claim.getDate());
    }

    private static Optional<Rate> inForce(java.util.stream.Stream<Rate> sheetRates, String grade, LocalDate day) {
        return sheetRates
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
        sheets.requireGrade(sheetId, grade);
        LocalDate today = sheets.load(sheetId, user).getToday();
        // Saved with a from-date on or after the sheet's today, the rate is forward-only: it
        // applies only to the claims added from now on.
        Long forwardAfter = from != null && today != null && !from.isBefore(today) ? Stamp.next() : null;
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        BigDecimal value = pct.setScale(2, RoundingMode.UNNECESSARY);
        Optional<Rate> existing = from == null
                ? rates.findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFromDate(sheetId, grade, from);
        Rate rate = existing
                .map(r -> {
                    versions.save(new RateVersion(r.getId(), r.getVersion(), r.getRate(), r.getToDate(),
                            r.getForwardAfter()));
                    r.setVersion(r.getVersion() + 1);
                    r.setRate(value);
                    r.setToDate(to);
                    r.setForwardAfter(forwardAfter);
                    return r;
                })
                .orElseGet(() -> {
                    Rate r = new Rate(sheetId, grade, from, to, value);
                    r.setForwardAfter(forwardAfter);
                    return r;
                });
        Rate saved = rates.saveAndFlush(rate);
        audit.recordOnCommit("RATE_SET sheet=" + sheetId + " by=" + user
                + " grade=" + grade + " rate=" + value.toPlainString()
                + (from != null ? " from=" + from : "")
                + (to != null ? " to=" + to : ""));
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** Withdraw the newest version of the grade's rate from a from-date (null: from the start), a
     *  steward only: the version before it, when there is one, applies again; with none the rate is
     *  removed. Refused when the user is not a steward (403) or there is no such rate (404). */
    @Transactional
    public Optional<Rate> withdraw(String sheetId, String user, String grade, LocalDate from) {
        sheets.lock(sheetId, user);
        if (roles.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward may withdraw a rate");
        }
        Rate rate = (from == null
                ? rates.findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFromDate(sheetId, grade, from))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such rate"));
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        List<RateVersion> older = versions.findByRateIdOrderByVersionAsc(rate.getId());
        Optional<Rate> result;
        if (older.isEmpty()) {
            rates.delete(rate);
            rates.flush();
            result = Optional.empty();
        } else {
            RateVersion previous = older.get(older.size() - 1);
            rate.setVersion(previous.getVersion());
            rate.setRate(previous.getRate());
            rate.setToDate(previous.getToDate());
            rate.setForwardAfter(previous.getForwardAfter());
            versions.delete(previous);
            versions.flush();
            result = Optional.of(rates.saveAndFlush(rate));
        }
        audit.recordOnCommit("RATE_WITHDRAWN sheet=" + sheetId + " by=" + user + " grade=" + grade
                + (from != null ? " from=" + from : ""));
        rollup.recordChanges(sheetId, user, before);
        return result;
    }
}
