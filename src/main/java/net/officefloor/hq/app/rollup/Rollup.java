package net.officefloor.hq.app.rollup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimFigures;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.rates.RateChain;
import net.officefloor.hq.app.settings.Setting;
import net.officefloor.hq.app.settings.DatedSettings;
import net.officefloor.hq.app.settings.SettingRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.pools.PoolService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's roll-up — each person's claimed, due-total and overdue-total, and the sheet's claimed-total, due-total
 * and overdue-total — as
 * the screen shows them. A change takes a {@link #snapshot} before it alters anything and calls {@link #audit}
 * once it has published its own lines; every figure the change moved is then audited after them, in the same
 * transaction (so a refused change writes none).
 */
@Service
public class Rollup {

    private static final String NA = "n/a";

    /** One person's figures, as shown. */
    record Figures(String name, String claimed, String dueTotal, String overdueTotal, long score) {}

    /** The sheet's figures at one moment: people in list order, then the totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal, String overdueTotal) {}

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateChain rates;
    private final SheetRepository sheets;
    private final ClaimFigures figures;
    private final DatedSettings settings;
    private final ApplicationEventPublisher events;
    private final SettingRepository undated;
    private final PersonSnapshotRepository snapshots;
    private final ObjectProvider<PoolService> pools;

    public Rollup(PersonRepository people, ClaimRepository claims, RateChain rates, SheetRepository sheets,
                  ClaimFigures figures, DatedSettings settings, ApplicationEventPublisher events,
                  SettingRepository undated, PersonSnapshotRepository snapshots, ObjectProvider<PoolService> pools) {
        this.pools = pools;
        this.snapshots = snapshots;
        this.undated = undated;
        this.settings = settings;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.sheets = sheets;
        this.figures = figures;
        this.events = events;
    }

    /** Each person's cut total now, by person id (a person with none is not in the map): the cap covers a person's
     *  due-total plus their cut total. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, BigDecimal> cutTotals(String sheetId) {
        return pools.getObject().cutTotals(sheetId);
    }

    /** The sheet's figures now. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Snapshot snapshot(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElseGet(LocalDate::now);
        List<Claim> all = claims.findBySheetIdOrderByIdDesc(sheetId);
        Map<Long, Figures> byPerson = new LinkedHashMap<>();
        BigDecimal claimedTotal = zero();
        List<BigDecimal> dues = new ArrayList<>();
        List<BigDecimal> overdues = new ArrayList<>();
        Map<Long, BigDecimal> cuts = null;
        List<Person> listed = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        Map<Long, Person> byId = new java.util.HashMap<>();
        listed.forEach(x -> byId.put(x.getId(), x));
        for (Person p : listed) {
            List<Claim> theirs = all.stream().filter(c -> c.getPersonId().equals(p.getId())).toList();
            BigDecimal claimed = zero();
            BigDecimal due = zero();
            BigDecimal overdue = zero();
            boolean anyFigure = false;
            // the cap is the one in force on the date of their latest claim that counts (none counting: no cap)
            LocalDate latest = null;
            BigDecimal settled = zero();
            int overdueCount = 0;
            for (Claim c : theirs) {
                // a held claim still counts in claimed; a correction is not claimed
                if (c.getCorrects() == null && ClaimFigures.countsClaimed(p, c, today)) claimed = claimed.add(c.getAmount());
            }
            for (Claim c : theirs) {
                if (!ClaimFigures.countsLive(p, c, today)) continue;
                if (latest == null || c.getDate().isAfter(latest)) latest = c.getDate();
                BigDecimal whole = figures.figureOf(sheetId, p, c);
                // their part: the claim's due less the parts of the people it is shared with
                BigDecimal f = figures.partFor(sheetId, byId::get, c, p.getId(), whole);
                boolean isOverdue = figures.isOverdue(sheetId, p, c, today);
                if (isOverdue) overdueCount++;
                if (f != null && c.getCorrects() == null
                        && c.getStatus() == net.officefloor.hq.app.claims.ClaimStatus.SETTLED) settled = settled.add(f);
                if (f != null) {
                    due = due.add(f);
                    anyFigure = true;
                    if (isOverdue) overdue = overdue.add(whole);
                }
            }
            // the parts this person holds of other people's claims, counted as those claims count for their own person
            for (Claim c : all) {
                if (c.getPersonId().equals(p.getId()) || c.getShares().isEmpty()) continue;
                Person owner = byId.get(c.getPersonId());
                if (owner == null || !ClaimFigures.countsLive(owner, c, today)) continue;
                if (c.getShares().stream().noneMatch(s -> s.getPersonId().equals(p.getId()))) continue;
                BigDecimal f = figures.partFor(sheetId, byId::get, c, p.getId(), figures.figureOf(sheetId, owner, c));
                if (f == null) continue;
                if (c.getCorrects() == null && c.getStatus() == net.officefloor.hq.app.claims.ClaimStatus.SETTLED) {
                    settled = settled.add(f);
                }
                due = due.add(f);
                anyFigure = true;
            }
            overdues.add(overdue);
            boolean rateToday = rates.inForce(sheetId, p.gradeOn(today), today).isPresent();
            var cap = latest == null ? Optional.<BigDecimal>empty() : Setting.capOf(settings.on(sheetId, Setting.CAP, latest));
            if (cap.isPresent() && cuts == null) cuts = cutTotals(sheetId);
            BigDecimal shownDue = Setting.capped(rateToday || anyFigure ? due : null, cap,
                    cuts == null ? null : cuts.get(p.getId()));
            claimedTotal = claimedTotal.add(claimed);
            if (shownDue != null) dues.add(shownDue);
            byPerson.put(p.getId(), new Figures(p.getName(), format(claimed), shownDue == null ? NA : format(shownDue),
                    format(overdue), score(settled, overdueCount)));
        }
        return new Snapshot(byPerson, format(claimedTotal), format(trimmedSum(dues)), format(trimmedSum(overdues)));
    }

    /** Publish a ROLLUP line for each person whose figures moved since {@code before} (a person added since counting
     *  as moved), then a TOTALS line when the sheet's totals moved. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void audit(String sheetId, String user, Snapshot before) {
        Snapshot after = snapshot(sheetId);
        List<RollupChanged> moved = new ArrayList<>();
        after.people().forEach((id, now) -> {
            Figures was = before.people().get(id);
            if (was == null || !Objects.equals(was.claimed(), now.claimed()) || !Objects.equals(was.dueTotal(), now.dueTotal())
                    || !Objects.equals(was.overdueTotal(), now.overdueTotal())) {
                moved.add(new RollupChanged(sheetId, user, now.name(), now.claimed(), now.dueTotal(),
                        now.overdueTotal()));
            }
        });
        moved.forEach(events::publishEvent);
        if (!before.claimedTotal().equals(after.claimedTotal()) || !before.dueTotal().equals(after.dueTotal())
                || !before.overdueTotal().equals(after.overdueTotal())) {
            events.publishEvent(new TotalsChanged(sheetId, user, after.claimedTotal(), after.dueTotal(),
                    after.overdueTotal()));
        }
        alerts(sheetId, user, before, after);
    }

    /** Publish an ALERT line, in list order, for each person whose due-total went from at or below the sheet's alert
     *  threshold (or none: n/a, or not yet listed) to above it; nothing when the threshold is blank. The threshold in
     *  force now is the one both sides are measured against, so a change of the threshold alone alerts no one. */
    private void alerts(String sheetId, String user, Snapshot before, Snapshot after) {
        Optional<BigDecimal> threshold = undated.findById(new Setting.Key(sheetId, Setting.ALERT_THRESHOLD))
                .map(Setting::getValue).filter(v -> v != null && !v.isBlank()).map(BigDecimal::new);
        if (threshold.isEmpty()) return;
        after.people().forEach((id, now) -> {
            Figures was = before == null ? null : before.people().get(id);
            if (above(now, threshold.get()) && !above(was, threshold.get())) {
                events.publishEvent(new AlertRaised(sheetId, user, now.name(), now.dueTotal()));
            }
        });
    }

    private static boolean above(Figures f, BigDecimal threshold) {
        return f != null && !NA.equals(f.dueTotal()) && new BigDecimal(f.dueTotal()).compareTo(threshold) > 0;
    }

    /** Publish the TOTALS line: the sheet's totals as they stand now, whether or not they moved. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void auditTotals(String sheetId, String user) {
        Snapshot now = snapshot(sheetId);
        events.publishEvent(new TotalsChanged(sheetId, user, now.claimedTotal(), now.dueTotal(), now.overdueTotal()));
    }

    /** Publish a ROLLUP line for every person, in list order, then the TOTALS line: the sheet's figures as they stand
     *  now, whether or not anything moved (a sheet made whole at once, as a clone is). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void auditAll(String sheetId, String user) {
        Snapshot now = snapshot(sheetId);
        now.people().values().forEach(f -> events.publishEvent(new RollupChanged(sheetId, user, f.name(), f.claimed(),
                f.dueTotal(), f.overdueTotal())));
        events.publishEvent(new TotalsChanged(sheetId, user, now.claimedTotal(), now.dueTotal(), now.overdueTotal()));
        alerts(sheetId, user, null, now);
    }

    /** Publish a SNAPSHOT line for each person, in list order, with their due-total as it stood in {@code at}, the
     *  sheet's figures on {@code day} (the day being left); each is kept for the person too. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void auditSnapshot(String sheetId, String user, LocalDate day, Snapshot at) {
        at.people().forEach((id, f) -> {
            snapshots.save(new PersonSnapshot(sheetId, id, day, f.dueTotal()));
            events.publishEvent(new SnapshotTaken(sheetId, user, f.name(), f.dueTotal()));
        });
        snapshots.flush();
    }

    /** A person's score, as the screen shows it: their settled figures (the due of their counted SETTLED claims that
     *  correct nothing)
     *  divided by 100, rounded half to even to a whole number, minus 5 for every counted overdue claim of theirs. */
    static long score(BigDecimal settled, int overdueCount) {
        return settled.movePointLeft(2).setScale(0, RoundingMode.HALF_EVEN).longValueExact() - 5L * overdueCount;
    }

    /** Publish a SCORE line for each person, in list order, with their score as it stood in {@code at}, the sheet's
     *  figures on the day being left; nothing unless the sheet's score log is on. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void auditScores(String sheetId, String user, Snapshot at) {
        boolean on = undated.findById(new Setting.Key(sheetId, Setting.SCORE_LOG)).map(Setting::getValue)
                .filter("on"::equals).isPresent();
        if (!on) return;
        at.people().values().forEach(f -> events.publishEvent(new ScoreLogged(sheetId, user, f.name(), f.score())));
    }

    /** The snapshots written for these people, oldest first, by person id. */
    @Transactional(readOnly = true)
    public Map<Long, List<PersonSnapshot>> snapshotsOf(java.util.Collection<Long> personIds) {
        Map<Long, List<PersonSnapshot>> by = new LinkedHashMap<>();
        if (personIds.isEmpty()) return by;
        for (PersonSnapshot s : snapshots.findByPersonIdInOrderByIdAsc(personIds)) {
            by.computeIfAbsent(s.getPersonId(), k -> new ArrayList<>()).add(s);
        }
        return by;
    }

    /** The sum of the people's figures, leaving out the single highest and the single lowest when there are three or
     *  more. */
    static BigDecimal trimmedSum(List<BigDecimal> figures) {
        BigDecimal sum = figures.stream().reduce(zero(), BigDecimal::add);
        if (figures.size() < 3) return sum;
        BigDecimal lo = figures.stream().min(BigDecimal::compareTo).orElseThrow();
        BigDecimal hi = figures.stream().max(BigDecimal::compareTo).orElseThrow();
        return sum.subtract(lo).subtract(hi);
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }

    private static String format(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_EVEN).toPlainString();
    }
}
