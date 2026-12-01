package net.officefloor.hq.app.rate;

import net.officefloor.hq.app.access.ViewerGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RateService {

    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    private final ViewerGuard viewers;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateLookup lookup;
    private final RateVersionRepository versions;
    private final net.officefloor.hq.app.grade.GradeService grades;
    private final net.officefloor.hq.app.access.AccessService access;

    public RateService(RateRepository rates, SheetService sheets, Audit audit, RollupService rollup, ViewerGuard viewers,
            PersonRepository people, ClaimRepository claims, RateLookup lookup,
            RateVersionRepository versions,
            net.officefloor.hq.app.grade.GradeService grades,
            net.officefloor.hq.app.access.AccessService access) {
        this.access = access;
        this.grades = grades;
        this.versions = versions;
        this.lookup = lookup;
        this.people = people;
        this.claims = claims;
        this.viewers = viewers;
        this.rates = rates;
        this.rollup = rollup;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's rates, by grade, then from-date (the one from the beginning of time first). */
    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return rates.findBySheetIdOrderByGradeAsc(sheetId).stream()
                .sorted(Comparator.comparing(Rate::getGrade)
                        .thenComparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }

    /** A rate of an ancestor sheet, `level` levels up (1: the parent). */
    public record Inherited(int level, Rate rate) {
    }

    /** The rates of the sheet's ancestors its own fall back to (see {@link RateLookup}), nearest
     *  first, each by grade, then from-date. */
    @Transactional(readOnly = true)
    public List<Inherited> inherited(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        List<String> chain = lookup.chain(sheetId);
        List<Inherited> all = new ArrayList<>();
        for (int level = 1; level < chain.size(); level++) {
            int at = level;
            rates.findBySheetIdOrderByGradeAsc(chain.get(level)).stream()
                    .sorted(Comparator.comparing(Rate::getGrade)
                            .thenComparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .forEach(rate -> all.add(new Inherited(at, rate)));
        }
        return all;
    }

    /** Set the grade's rate from a date (null: from the beginning of time) through a date (null: no
     *  end; refused when before the from-date), replacing any rate the
     *  grade had with that same from-date: the value replaced is kept as an older version and the
     *  rate becomes its newest version. */
    @Transactional
    public Rate set(String sheetId, String user, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        viewers.requireEditor(sheetId, user);
        LocalDate today = sheets.today(sheetId);
        grades.requireGrade(sheetId, grade);
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A to-date is not before the from-date");
        }
        RollupService.Snapshot before = rollup.capture(sheetId);
        Rate rate = rates.findExact(sheetId, grade, from).orElse(null);
        if (rate == null) {
            rate = new Rate(sheetId, grade, from, to, pct);
        } else {
            versions.save(new RateVersion(sheetId, rate.getId(), rate.getVersion(), rate.getPct(), rate.getTo()));
            rate.setVersion(rate.getVersion() + 1);
            rate.setPct(pct);
            rate.setTo(to);
        }
        // a from-date on or after today makes it forward-only: it applies to claims added from now on
        rate.setForwardAfter(from != null && !from.isBefore(today) ? claims.lastAddedMark() : null);
        rate = rates.saveAndFlush(rate);
        List<String> fields = new ArrayList<>(List.of("grade=" + grade, "rate=" + pct.toPlainString()));
        if (from != null) {
            fields.add("from=" + from);
        }
        if (to != null) {
            fields.add("to=" + to);
        }
        audit.change("RATE_SET", sheetId, user, fields.toArray(String[]::new));
        rollup.record(sheetId, user, before);
        return rate;
    }

    /** Withdraw the newest version of the grade's rate with this from-date (null: from the beginning
     *  of time): the version before it, when there is one, applies again; with none, the rate is
     *  removed. Refused for anyone but a steward, and when the grade has no rate with that from-date. */
    @Transactional
    public void withdraw(String sheetId, String user, String grade, LocalDate from) {
        viewers.requireNotArchived(sheetId);
        sheets.today(sheetId); // refuses a sheet never loaded
        if (access.roleOf(sheetId, user) != net.officefloor.hq.app.access.Role.steward) {
            throw new net.officefloor.hq.app.access.ActionRefusedException("Only a steward may withdraw a rate");
        }
        Rate rate = rates.findExact(sheetId, grade, from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such rate"));
        RollupService.Snapshot before = rollup.capture(sheetId);
        List<RateVersion> older = versions.findByRateIdOrderByVersionAsc(rate.getId());
        if (older.isEmpty()) {
            rates.delete(rate);
        } else {
            RateVersion previous = older.get(older.size() - 1);
            rate.setVersion(previous.getVersion());
            rate.setPct(previous.getPct());
            rate.setTo(previous.getTo());
            versions.delete(previous);
            rates.save(rate);
        }
        rates.flush();
        List<String> fields = new ArrayList<>(List.of("grade=" + grade));
        if (from != null) {
            fields.add("from=" + from);
        }
        audit.change("RATE_WITHDRAWN", sheetId, user, fields.toArray(String[]::new));
        rollup.record(sheetId, user, before);
    }

    /** What a candidate rate would change: how many claims would show a different due, and the sum of
     *  the differences (new due minus current due; an n/a due counts as 0.00). */
    public record Preview(int count, BigDecimal diff) {
    }

    /**
     * Preview `pct` as the grade's rate on every date: over the OPEN and PENDING claims, bound by no
     * statement, whose person's grade in force on the claim's date is `grade`, how many would show a
     * different due and the sum of the differences. Saves nothing and writes nothing to the audit.
     */
    @Transactional(readOnly = true)
    public Preview preview(String sheetId, String grade, BigDecimal pct) {
        sheets.today(sheetId); // refuses a sheet never loaded
        java.util.Map<Long, Person> byId = new java.util.HashMap<>();
        for (Person person : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            byId.put(person.getId(), person);
        }
        int count = 0;
        BigDecimal diff = BigDecimal.ZERO.setScale(2);
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            Person person = byId.get(claim.getPersonId());
            if (person == null || !claim.getStatus().isOutstanding() || claim.isBound()
                    || claim.getSettledDue() != null || !grade.equals(person.gradeOn(claim.getDate()))) {
                continue;
            }
            BigDecimal current = rollup.due(sheetId, person, claim);
            BigDecimal next = rollup.dueAtRate(sheetId, person, claim, pct);
            if (current != null && current.compareTo(next) == 0) {
                continue;
            }
            count++;
            diff = diff.add(next.subtract(current == null ? BigDecimal.ZERO : current));
        }
        return new Preview(count, diff.setScale(2));
    }
}
