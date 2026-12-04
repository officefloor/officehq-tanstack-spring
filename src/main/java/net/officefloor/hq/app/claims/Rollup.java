package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetSettings;
import org.springframework.stereotype.Component;

/**
 * The sheet's rollup figures — each person's claimed, due-total and overdue-total, and the sheet's
 * claimed-total, due-total and overdue-total — as the screen shows them. A change takes a {@link #snapshot} before it alters
 * anything and calls {@link #recordChanges} after its own audit lines: one ROLLUP line per person
 * whose figures moved (people in list order, by position; a new person counts as moved), then a
 * TOTALS line when the sheet's totals moved, then one ALERT line per person (in list order) whose
 * due-total went from at or below the sheet's alert threshold (or none) to above it.
 */
@Component
public class Rollup {

    /**
     * A person's figures as shown: claimed, due-total (n/a when null) and overdue-total, and their
     * score: their settled-total (leaving out corrections) divided by 100, minus 5 for each overdue claim of theirs that
     * counts, rounded half to even to a whole number.
     */
    public record Figures(String name, String claimed, String dueTotal, String overdueTotal, String score,
            String settledTotal, String openTotal) {
        boolean sameAs(Figures other) {
            return other != null && claimed.equals(other.claimed) && dueTotal.equals(other.dueTotal)
                    && overdueTotal.equals(other.overdueTotal);
        }
    }

    /** Every person's figures (by id, in list order) and the sheet's totals. */
    public record Snapshot(Map<Long, Figures> people, String claimedTotal, String dueTotal,
            String overdueTotal) {
    }

    private final SheetRepository sheets;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final Dues dues;
    private final Audit audit;
    private final SheetSettings settings;

    public Rollup(SheetRepository sheets, PersonRepository people, ClaimRepository claims, Dues dues,
            Audit audit, SheetSettings settings) {
        this.settings = settings;
        this.sheets = sheets;
        this.people = people;
        this.claims = claims;
        this.dues = dues;
        this.audit = audit;
    }

    /** The sheet's figures now. */
    public Snapshot snapshot(String sheetId) {
        LocalDate today = sheets.findById(sheetId).map(Sheet::getToday).orElse(null);
        Map<Long, List<Claim>> byPerson = new LinkedHashMap<>();
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            byPerson.computeIfAbsent(claim.getPersonId(), id -> new ArrayList<>()).add(claim);
        }
        List<Person> listed = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        // the parts people hold of others' claims that count: each holder's due, and settled (corrections left out)
        Map<Long, List<BigDecimal>> heldDue = new LinkedHashMap<>();
        Map<Long, BigDecimal> heldSettled = new LinkedHashMap<>();
        // and for the settled-total and open-total: settled (corrections in) and OPEN or PENDING
        Map<Long, BigDecimal> heldSplitSettled = new LinkedHashMap<>();
        Map<Long, BigDecimal> heldOpen = new LinkedHashMap<>();
        if (today != null) {
            for (Person owner : listed) {
                for (Claim claim : byPerson.getOrDefault(owner.getId(), List.<Claim>of())) {
                    if (claim.getShares().isEmpty() || !claim.counts() || !claim.countsLive(owner, today)) {
                        continue;
                    }
                    BigDecimal shown = dues.shown(sheetId, owner, claim, today);
                    for (Claim.Share share : claim.getShares()) {
                        BigDecimal part = dues.part(sheetId, claim, share, shown);
                        if (part == null) {
                            continue;
                        }
                        heldDue.computeIfAbsent(share.personId(), id -> new ArrayList<>()).add(part);
                        if (claim.getStatus() == ClaimStatus.SETTLED && !claim.correctsAnother()) {
                            heldSettled.merge(share.personId(), part, BigDecimal::add);
                        }
                        if (claim.getStatus() == ClaimStatus.SETTLED) {
                            heldSplitSettled.merge(share.personId(), part, BigDecimal::add);
                        } else if (isOpen(claim)) {
                            heldOpen.merge(share.personId(), part, BigDecimal::add);
                        }
                    }
                }
            }
        }
        Map<Long, Figures> figures = new LinkedHashMap<>();
        BigDecimal claimedTotal = BigDecimal.ZERO.setScale(2);
        List<BigDecimal> dueFigures = new ArrayList<>();
        List<BigDecimal> overdueFigures = new ArrayList<>();
        for (Person person : listed) {
            // a hold leaves a claim in every total; only a reached retirement takes unbound OPEN claims out
            List<Claim> all = byPerson.getOrDefault(person.getId(), List.<Claim>of());
            List<Claim> theirs = all.stream().filter(claim -> claim.countsLive(person, today)).toList();
            BigDecimal claimed = BigDecimal.ZERO.setScale(2);
            for (Claim claim : all) {
                if (!claim.countsClaimed(person, today)) {
                    continue;
                }
                // a correction (one that corrects another claim) is left out of claimed
                if (claim.counts() && !claim.correctsAnother()) {
                    claimed = claimed.add(claim.getAmount());
                }
            }
            BigDecimal due = today == null ? null : dues.total(sheetId, person, theirs,
                    heldDue.getOrDefault(person.getId(), List.of()), today);
            // overdue: OPEN or PENDING with its due-by (plus its grade's grace) before today; the dues shown (n/a adds nothing)
            BigDecimal overdue = BigDecimal.ZERO.setScale(2);
            BigDecimal settled = BigDecimal.ZERO.setScale(2);
            BigDecimal splitSettled = BigDecimal.ZERO.setScale(2);
            BigDecimal open = BigDecimal.ZERO.setScale(2);
            int overdueCount = 0;
            if (today != null) {
                for (Claim claim : theirs) {
                    if (claim.getStatus() == ClaimStatus.SETTLED || isOpen(claim)) {
                        BigDecimal shown = dues.shown(sheetId, person, claim, today);
                        BigDecimal own = shown == null ? BigDecimal.ZERO : dues.ownPart(sheetId, claim, shown);
                        if (claim.getStatus() == ClaimStatus.SETTLED) {
                            splitSettled = splitSettled.add(own);
                        } else {
                            open = open.add(own);
                        }
                    }
                    // the score's settled figures leave out corrections (claims that correct another)
                    if (claim.getStatus() == ClaimStatus.SETTLED && !claim.correctsAnother()) {
                        BigDecimal shown = dues.shown(sheetId, person, claim, today);
                        if (shown != null) {
                            settled = settled.add(dues.ownPart(sheetId, claim, shown));
                        }
                    }
                    if (dues.isOverdue(sheetId, person, claim, today)) {
                        overdueCount++;
                        BigDecimal shown = dues.shown(sheetId, person, claim, today);
                        if (shown != null) {
                            overdue = overdue.add(shown);
                        }
                    }
                }
            }
            settled = settled.add(heldSettled.getOrDefault(person.getId(), BigDecimal.ZERO));
            splitSettled = splitSettled.add(heldSplitSettled.getOrDefault(person.getId(), BigDecimal.ZERO));
            open = open.add(heldOpen.getOrDefault(person.getId(), BigDecimal.ZERO));
            overdueFigures.add(overdue);
            claimedTotal = claimedTotal.add(claimed);
            if (due != null) {
                dueFigures.add(due);
            }
            figures.put(person.getId(), new Figures(person.getName(), money(claimed), money(due), money(overdue),
                    score(settled, overdueCount), money(splitSettled), money(open)));
        }
        return new Snapshot(figures, money(claimedTotal), money(trimmedSum(dueFigures)),
                money(trimmedSum(overdueFigures)));
    }

    /**
     * The parts {@code holderId} holds of other people's claims that count live on {@code today}:
     * each holder's part ({@link Dues#part}, as the rollup counts them in their due-total).
     */
    public List<BigDecimal> heldBy(String sheetId, long holderId, LocalDate today) {
        Map<Long, Person> owners = new LinkedHashMap<>();
        people.findBySheetIdOrderByPositionAscIdAsc(sheetId).forEach(p -> owners.put(p.getId(), p));
        List<BigDecimal> held = new ArrayList<>();
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            Person owner = owners.get(claim.getPersonId());
            if (owner == null || claim.getShares().isEmpty() || !claim.counts() || !claim.countsLive(owner, today)) {
                continue;
            }
            for (Claim.Share share : claim.getShares()) {
                if (share.personId() != holderId) {
                    continue;
                }
                BigDecimal part = dues.part(sheetId, claim, share, dues.shown(sheetId, owner, claim, today));
                if (part != null) {
                    held.add(part);
                }
            }
        }
        return held;
    }

    /** Whether a claim is OPEN or PENDING. */
    private static boolean isOpen(Claim claim) {
        return claim.getStatus() == ClaimStatus.OPEN || claim.getStatus() == ClaimStatus.PENDING;
    }

    /** The score: the settled-total / 100, minus 5 per overdue claim, rounded half to even. */
    private static String score(BigDecimal settled, int overdueCount) {
        return settled.movePointLeft(2).subtract(BigDecimal.valueOf(5L * overdueCount))
                .setScale(0, java.math.RoundingMode.HALF_EVEN).toPlainString();
    }

    /**
     * The sum of the people's figures, leaving out the single highest and the single lowest when
     * there are three or more.
     */
    public static BigDecimal trimmedSum(List<BigDecimal> values) {
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (BigDecimal value : values) {
            sum = sum.add(value);
        }
        if (values.size() >= 3) {
            BigDecimal max = values.stream().max(BigDecimal::compareTo).orElseThrow();
            BigDecimal min = values.stream().min(BigDecimal::compareTo).orElseThrow();
            sum = sum.subtract(max).subtract(min);
        }
        return sum;
    }

    /**
     * Records (on commit) one SNAPSHOT line per person, in list order, with their due-total as it
     * stood in {@code before} — written when the sheet's today changes, for the day being left —
     * and keeps each on its person, to be shown as their snapshot lines.
     */
    public void recordSnapshot(String sheetId, String user, LocalDate left, Snapshot before) {
        before.people().forEach((id, figures) -> people.findById(id)
                .ifPresent(person -> person.addSnapshot(left, figures.dueTotal())));
        before.people().values().forEach(figures -> audit.recordOnCommit("SNAPSHOT sheet=" + sheetId
                + " by=" + user + " name=" + figures.name() + " due-total=" + figures.dueTotal()));
    }

    /**
     * Records (on commit) one SCORE line per person, in list order, with their score as it stood
     * in {@code before} — written when the sheet's today changes while the score log is on, before
     * the SNAPSHOT lines.
     */
    public void recordScores(String sheetId, String user, Snapshot before) {
        if (!settings.scoreLog(sheetId)) {
            return;
        }
        before.people().values().forEach(figures -> audit.recordOnCommit("SCORE sheet=" + sheetId
                + " by=" + user + " name=" + figures.name() + " score=" + figures.score()));
    }

    /** Records (on commit) the figures that moved since {@code before}. */
    public void recordChanges(String sheetId, String user, Snapshot before) {
        Snapshot after = snapshot(sheetId);
        after.people().forEach((id, now) -> {
            if (!now.sameAs(before.people().get(id))) {
                audit.recordOnCommit("ROLLUP sheet=" + sheetId + " by=" + user
                        + " person=" + now.name()
                        + " claimed=" + now.claimed()
                        + " due-total=" + now.dueTotal()
                        + " overdue-total=" + now.overdueTotal());
            }
        });
        if (!after.claimedTotal().equals(before.claimedTotal()) || !after.dueTotal().equals(before.dueTotal())
                || !after.overdueTotal().equals(before.overdueTotal())) {
            audit.recordOnCommit("TOTALS sheet=" + sheetId + " by=" + user
                    + " claimed-total=" + after.claimedTotal()
                    + " due-total=" + after.dueTotal()
                    + " overdue-total=" + after.overdueTotal());
        }
        BigDecimal threshold = settings.alertThreshold(sheetId);
        if (threshold != null) {
            after.people().forEach((id, now) -> {
                Figures was = before.people().get(id);
                if (above(now.dueTotal(), threshold) && (was == null || !above(was.dueTotal(), threshold))) {
                    audit.recordOnCommit("ALERT sheet=" + sheetId + " by=" + user + " name=" + now.name()
                            + " due-total=" + now.dueTotal());
                }
            });
        }
    }

    /** Whether the due-total shown (n/a: none) is above the threshold. */
    private static boolean above(String dueTotal, BigDecimal threshold) {
        return dueTotal != null && !dueTotal.equals("n/a") && new BigDecimal(dueTotal).compareTo(threshold) > 0;
    }

    /**
     * Records (on commit) every figure the sheet has now, as though it had none before: one ROLLUP
     * line per person, in list order, then its TOTALS line — for a sheet that arrived whole.
     */
    public void recordAll(String sheetId, String user) {
        recordChanges(sheetId, user, new Snapshot(Map.of(), null, null, null));
    }

    private static String money(BigDecimal value) {
        return value == null ? "n/a" : value.setScale(2).toPlainString();
    }
}
