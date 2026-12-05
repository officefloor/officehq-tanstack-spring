package net.officefloor.hq.app.rate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A sheet's rate for a grade: a percent with two decimals, in force from its from-date (or from the
 * beginning of time when it has none) until the grade's next rate, and never after its to-date
 * (inclusive) when it has one.
 * <p>
 * A rate saved with a from-date on or after the sheet's today is forward-only: it applies only to
 * claims added after it was saved ({@link #appliesTo}); claims already on the sheet keep using the
 * version of the rate (or the other rates) that applied to them. The rates panel, preview and
 * calendar show the rate in force without regard to this ({@link #inForce}); a claim is priced by
 * {@link #inForceFor}.
 */
@Entity
@Table(name = "rate")
public class Rate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "grade", nullable = false)
    private String grade;

    @Column(name = "from_date")
    private LocalDate from;

    @Column(name = "to_date")
    private LocalDate to;

    @Column(name = "pct", nullable = false, precision = 7, scale = 2)
    private BigDecimal pct;

    /** The number of the newest version, the one this row holds: 1 for a rate set once. */
    @Column(name = "version", nullable = false)
    private int version = 1;

    /**
     * For a forward-only rate, the highest claim id in the store when it was saved: it applies only to
     * claims added after that. Null when it applies to every claim.
     */
    @Column(name = "after_claim")
    private Long afterClaim;

    /** The older versions of this rate, oldest first, when loaded with them (see RateChain). Not stored. */
    @Transient
    private List<RateVersion> older = List.of();

    /** How many sheets up this rate comes from: 0 for the sheet's own, 1 its parent's, and so on. Not stored. */
    @Transient
    private int level;

    protected Rate() {
    }

    /** A copy of this rate as an ancestor's, {@code level} sheets up; not stored. */
    public Rate inherited(int level) {
        Rate copy = new Rate(sheetId, grade, from, to, pct);
        copy.version = version;
        copy.level = level;
        copy.afterClaim = afterClaim;
        copy.older = older;
        return copy;
    }

    /** How many sheets up this rate comes from: 0 for the sheet's own. */
    public int getLevel() {
        return level;
    }

    public Rate(String sheetId, String grade, LocalDate from, LocalDate to, BigDecimal pct) {
        this(sheetId, grade, from, to, pct, null);
    }

    /** A rate; {@code afterClaim} non-null makes it forward-only, for claims added after that id. */
    public Rate(String sheetId, String grade, LocalDate from, LocalDate to, BigDecimal pct, Long afterClaim) {
        this.afterClaim = afterClaim;
        this.sheetId = sheetId;
        this.grade = grade;
        this.from = from;
        this.to = to;
        setPct(pct);
    }

    /** A copy of this rate, with its version number, for another sheet; not stored. */
    public Rate copyFor(String targetSheetId) {
        Rate copy = new Rate(targetSheetId, grade, from, to, pct);
        copy.version = version;
        copy.afterClaim = afterClaim;
        return copy;
    }

    /** The number of the newest version, the one in force: 1 for a rate set once. */
    public int getVersion() {
        return version;
    }

    /**
     * Make a new value the newest version, returning the version it replaces (to be kept as an
     * older version). {@code afterClaim} is the new version's (null: it applies to every claim).
     */
    public RateVersion replaceWith(BigDecimal pct, LocalDate to, Long afterClaim) {
        RateVersion older = new RateVersion(sheetId, grade, from, version, this.pct, this.to, this.afterClaim);
        setPct(pct);
        this.to = to;
        this.afterClaim = afterClaim;
        version++;
        return older;
    }

    /**
     * Withdraw the newest version: the older version given (the one just before it) becomes the
     * newest again, with its percent, to-date, forward-only claim id and number.
     */
    public void restore(RateVersion previous) {
        setPct(previous.getPct());
        this.to = previous.getTo();
        this.afterClaim = previous.getAfterClaim();
        this.version = previous.getVersion();
    }

    /** For a forward-only rate, the highest claim id when it was saved; null when it applies to every claim. */
    public Long getAfterClaim() {
        return afterClaim;
    }

    /** The older versions of this rate, oldest first, as loaded with it (empty when not loaded). */
    public List<RateVersion> getOlder() {
        return older;
    }

    /** Attach the rate's older versions (oldest first); not stored. */
    public void setOlder(List<RateVersion> older) {
        this.older = List.copyOf(older);
    }

    /** Whether a version saved after the claim with this id (null: for every claim) applies to a claim. */
    private static boolean appliesTo(Long afterClaim, Long claimSeq) {
        return afterClaim == null || claimSeq == null || claimSeq > afterClaim;
    }

    /**
     * The rate as it applies to a claim (by where it stands in the order claims were added, see
     * {@code Claim#getAddedSeq}): its newest version that applies to the claim, or empty when none
     * does (every version was saved forward-only after the claim was added). Not stored.
     */
    public Optional<Rate> appliesTo(Long claimSeq) {
        if (appliesTo(afterClaim, claimSeq)) {
            return Optional.of(this);
        }
        for (int i = older.size() - 1; i >= 0; i--) {
            RateVersion v = older.get(i);
            if (appliesTo(v.getAfterClaim(), claimSeq)) {
                Rate copy = new Rate(sheetId, grade, from, v.getTo(), v.getPct());
                copy.version = v.getVersion();
                copy.level = level;
                copy.afterClaim = v.getAfterClaim();
                return Optional.of(copy);
            }
        }
        return Optional.empty();
    }

    /**
     * The rate that prices a claim of a grade on a date: as {@link #inForce}, but of the rates (and
     * their versions) that apply to the claim — a forward-only rate saved after the claim was added
     * is left out.
     */
    public static Optional<Rate> inForceFor(Collection<Rate> rates, String grade, LocalDate date, Long claimSeq) {
        List<Rate> applying = new ArrayList<>();
        for (Rate r : rates) {
            r.appliesTo(claimSeq).ifPresent(applying::add);
        }
        return inForce(applying, grade, date);
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getGrade() {
        return grade;
    }

    /** The date the rate applies from; null when it applies from the beginning of time. */
    public LocalDate getFrom() {
        return from;
    }

    /** The last date the rate applies on; null when it runs until the grade's next rate. */
    public LocalDate getTo() {
        return to;
    }

    public void setTo(LocalDate to) {
        this.to = to;
    }

    /** Whether the rate has ended before the date (a rate with no to-date never has). */
    public boolean endedBefore(LocalDate date) {
        return to != null && to.isBefore(date);
    }

    public BigDecimal getPct() {
        return pct;
    }

    public void setPct(BigDecimal pct) {
        this.pct = pct.setScale(2, RoundingMode.UNNECESSARY);
    }

    /** Whether this rate has started by the date (a rate with no from-date always has). */
    public boolean startedBy(LocalDate date) {
        return from == null || !from.isAfter(date);
    }

    /**
     * The rate in force for a grade on a date: of the grade's rates started by then, the one with the
     * latest from-date (a rate with no from-date comes first), unless that rate has ended before the
     * date. When none of the sheet's own applies, the parent's (level 1) are taken the same way, then
     * the parent's parent, and so on. Empty when none applies.
     */
    public static Optional<Rate> inForce(Collection<Rate> rates, String grade, LocalDate date) {
        int deepest = rates.stream().mapToInt(Rate::getLevel).max().orElse(0);
        for (int level = 0; level <= deepest; level++) {
            Optional<Rate> found = inForceAt(rates, level, grade, date);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private static Optional<Rate> inForceAt(Collection<Rate> rates, int level, String grade, LocalDate date) {
        return rates.stream()
                .filter(r -> r.getLevel() == level && r.getGrade().equals(grade) && r.startedBy(date))
                .max(Comparator.comparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .filter(r -> !r.endedBefore(date));
    }
}
