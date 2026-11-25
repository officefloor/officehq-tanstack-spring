package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.persistence.CascadeType;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimStatus;

/** A person kept on a sheet: a name and a grade (A, B or C), dated. */
@Entity
@Table(name = "person")
public class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false)
    private String name;

    /** The grades the person was given, each from its from-date; the first has none. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private List<PersonGrade> grades = new ArrayList<>();

    /** The person's own terms in days; null when they have none. A claim created for them is then
     *  due by its date plus these, ahead of their grade's and the sheet's terms. */
    @Column(name = "terms")
    private Integer terms;

    /** The person's own terms recorded from a from-date, each in force until the next later one;
     *  before the earliest, {@link #terms} applies. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonTerms> datedTerms = new HashSet<>();

    /** The person's contact, trimmed and lower-cased; null when they have none. Unique on the sheet. */
    @Column(name = "contact")
    private String contact;

    /** The reason a steward flagged the person (null: never flagged). */
    @Column(name = "flag_reason")
    private String flagReason;

    /** The last day the flag is in force, by the sheet's today (null: never flagged). */
    @Column(name = "flag_until")
    private LocalDate flagUntil;

    /** The user who may approve or reject the person's PENDING claims as a steward may (null: none). */
    @Column(name = "approver")
    private String approver;

    /** The person's tags: lower-cased, without repeats, sorted and comma separated; '' when none.
     *  A claim counts in a tag's total when it or its person carries the tag. */
    @Column(name = "tags", nullable = false)
    private String tags = "";

    /** The person's place in the sheet's list (people are listed by it, then by id); a new person
     *  goes to the end. Changed only by a move, which leaves the version as it is. */
    @Column(name = "position", nullable = false)
    private int position;

    /** Raised on every save; an edit made from an older version is refused. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /** The date the person is retired from; null when not retired. Set means retired at once. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The person's holds: while one covers a claim's date, their OPEN claims not bound by a
     *  statement count in no live total. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonHold> holds = new HashSet<>();

    /** The person's past retirements, each ended by an unretire. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonRetirement> retirements = new HashSet<>();

    /** The person's snapshot lines, one per SNAPSHOT written for them, as kept. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "person_id", nullable = false)
    private Set<PersonSnapshot> snapshots = new HashSet<>();

    /** The sheet's today when the person was added; null: before this was kept. */
    @Column(name = "added_on")
    private LocalDate addedOn;

    /** The sheet's today when the retirement date was last set; null: before this was kept. */
    @Column(name = "retired_recorded_on")
    private LocalDate retiredRecordedOn;

    /** The sheet the person was transferred from (their last transfer); null: never transferred. */
    @Column(name = "transferred_from")
    private String transferredFrom;

    /** The arriving sheet's today when the person was last transferred; null: never transferred. */
    @Column(name = "transferred_on")
    private LocalDate transferredOn;

    protected Person() {}

    public Person(String sheetId, String name, String grade, LocalDate addedOn) {
        this.sheetId = sheetId;
        this.name = name;
        this.addedOn = addedOn;
        this.grades.add(new PersonGrade(grade, null, addedOn));
    }

    public LocalDate getAddedOn() { return addedOn; }

    public int getPosition() { return position; }

    public void setPosition(int position) { this.position = position; }

    /** Whether the person had been added by the end of the date. */
    public boolean addedBy(LocalDate date) { return addedOn == null || !addedOn.isAfter(date); }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    /** The sheet the person was transferred from; null when they were never transferred. */
    public String getTransferredFrom() { return transferredFrom; }

    /** The arriving sheet's today of the person's last transfer; null when never transferred. */
    public LocalDate getTransferredOn() { return transferredOn; }

    public void setTransferredOn(LocalDate transferredOn) { this.transferredOn = transferredOn; }

    /** Moves the person to another sheet (a transfer): their holds stay behind, and the sheet they
     *  leave is kept as the one they came from. */
    public void moveToSheet(String sheetId) {
        this.transferredFrom = this.sheetId;
        this.sheetId = sheetId;
        this.holds.clear();
    }

    /** Parks a merged person on a sheet of their own (no user can load it) until the merge is undone:
     *  their holds and contact are dropped, as a merge drops them. */
    void park(String parkedSheetId) {
        this.sheetId = parkedSheetId;
        this.holds.clear();
        this.contact = null;
    }

    /** Brings a parked person back to the sheet at the position given (the end of its list). */
    void unpark(String sheetId, int position) {
        this.sheetId = sheetId;
        this.position = position;
    }

    public String getName() { return name; }

    public void setName(String name) { this.name = name; }

    public long getVersion() { return version; }

    /** The grades the person was given, the one with no from-date first, then by from-date. */
    public List<PersonGrade> getGrades() {
        return grades.stream().sorted(Comparator.comparing(PersonGrade::getFromDate,
                Comparator.nullsFirst(Comparator.naturalOrder()))).toList();
    }

    /** The grade in force on the date: the one with the latest from-date on or before it (the first
     *  grade, with no from-date, applies from the beginning of time). */
    public String gradeOn(LocalDate date) {
        PersonGrade best = null;
        for (PersonGrade g : getGrades()) {
            if (g.getFromDate() == null || !g.getFromDate().isAfter(date)) {
                best = g;
            }
        }
        return best == null ? null : best.getGrade();
    }

    /** The grade in force on the date as the grades stood at the end of {@code asOf}: only those
     *  recorded while the sheet's today was on or before it. */
    public String gradeOn(LocalDate date, LocalDate asOf) {
        PersonGrade best = null;
        for (PersonGrade g : getGrades()) {
            if (g.recordedBy(asOf) && (g.getFromDate() == null || !g.getFromDate().isAfter(date))) {
                best = g;
            }
        }
        return best == null ? gradeOn(date) : best.getGrade();
    }

    /** Records the grade from the date, replacing the one recorded for that same from-date, on the
     *  sheet's today {@code recordedOn}. */
    public void setGradeFrom(String grade, LocalDate from, LocalDate recordedOn) {
        for (PersonGrade g : grades) {
            if (Objects.equals(g.getFromDate(), from)) {
                g.setGrade(grade);
                g.setRecordedOn(recordedOn);
                return;
            }
        }
        grades.add(new PersonGrade(grade, from, recordedOn));
    }

    /** Every grade record on {@code from} becomes {@code into} (each keeps its from-date and the
     *  day it was recorded); whether any changed. */
    public boolean regradeAll(String from, String into) {
        boolean changed = false;
        for (PersonGrade g : grades) {
            if (from.equals(g.getGrade())) {
                g.setGrade(into);
                changed = true;
            }
        }
        return changed;
    }

    public Integer getTerms() { return terms; }

    public void setTerms(Integer terms) { this.terms = terms; }

    /** The person's dated terms, by from-date. */
    public List<PersonTerms> getDatedTerms() {
        return datedTerms.stream().sorted(Comparator.comparing(PersonTerms::getFromDate)).toList();
    }

    /** The person's own terms in force on the date: those with the latest from-date on or before it,
     *  else the ones from the beginning of time (null: none in force). */
    public Integer termsOn(LocalDate date) {
        PersonTerms best = null;
        for (PersonTerms t : datedTerms) {
            if (date != null && !t.getFromDate().isAfter(date)
                    && (best == null || t.getFromDate().isAfter(best.getFromDate()))) {
                best = t;
            }
        }
        return best != null ? best.getTerms() : terms;
    }

    /** Records the terms (null: none) from the date, replacing those recorded for that same
     *  from-date; whether anything changed. */
    public boolean setTermsFrom(Integer value, LocalDate from) {
        for (PersonTerms t : datedTerms) {
            if (t.getFromDate().equals(from)) {
                if (Objects.equals(t.getTerms(), value)) {
                    return false;
                }
                t.setTerms(value);
                return true;
            }
        }
        datedTerms.add(new PersonTerms(from, value));
        return true;
    }

    public String getContact() { return contact; }

    public String getFlagReason() { return flagReason; }

    public LocalDate getFlagUntil() { return flagUntil; }

    public String getApprover() { return approver; }

    public void setApprover(String approver) { this.approver = approver; }

    /** Flags the person with the reason until the date (inclusive). */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    /** Whether the person's flag is in force on the day: on or before its until-date. */
    public boolean isFlaggedOn(LocalDate day) {
        return flagReason != null && flagUntil != null && !day.isAfter(flagUntil);
    }

    public void setContact(String contact) { this.contact = contact; }

    public String getTags() { return tags; }

    public void setTags(String tags) { this.tags = tags == null ? "" : tags; }

    public LocalDate getRetiredFrom() { return retiredFrom; }

    /** Retires the person from the date, set on the sheet's today {@code recordedOn}. */
    public void setRetiredFrom(LocalDate retiredFrom, LocalDate recordedOn) {
        this.retiredFrom = retiredFrom;
        this.retiredRecordedOn = recordedOn;
    }

    /** Whether, as things stood at the end of {@code asOf} (with it as the sheet's today), the person
     *  had reached a retirement date set by then. */
    public boolean hasRetiredBy(LocalDate asOf, boolean asStood) {
        if (!asStood) {
            return hasRetiredBy(asOf);
        }
        return retiredFrom != null && (retiredRecordedOn == null || !retiredRecordedOn.isAfter(asOf))
                && !asOf.isBefore(retiredFrom);
    }

    /** Whether a hold added by the end of {@code asOf} covers the date. */
    public boolean isHeldOn(LocalDate date, LocalDate asOf) {
        return holds.stream().anyMatch(h -> h.recordedBy(asOf) && h.covers(date));
    }

    /** Whether the person has any hold, whatever its dates. */
    public boolean isHeld() { return !holds.isEmpty(); }

    /** The person's holds, by from-date then as added. */
    public List<PersonHold> getHolds() {
        return holds.stream().sorted(Comparator.comparing(PersonHold::getFromDate)
                .thenComparing(PersonHold::getId, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    /** Adds a hold from the date to the date (null: no end), on the sheet's today {@code recordedOn}. */
    public void addHold(LocalDate from, LocalDate to, LocalDate recordedOn) {
        holds.add(new PersonHold(from, to, recordedOn));
    }

    /** Whether a hold covers the date. */
    public boolean isHeldOn(LocalDate date) {
        return holds.stream().anyMatch(h -> h.covers(date));
    }

    /** Whether the claim counts toward the person's live totals on the sheet's today: a counting
     *  status, except an OPEN (or PENDING) claim not bound by a statement that is dated within one of
     *  whose person's retirement date the sheet's today has reached (a hold takes nothing out). */
    public boolean countsLive(Claim claim, LocalDate today) {
        ClaimStatus status = claim.getStatus();
        if (!status.counts()) {
            return false;
        }
        return !isHeld(claim, today);
    }

    /** Whether the person's retirement takes the claim out of the live totals on the sheet's
     *  today: an OPEN or PENDING claim not bound by a statement, with the sheet's today on or after
     *  their retirement date. A hold (the person's or the claim's) takes nothing out of any total;
     *  it only takes the person's cut in the pools. */
    public boolean isHeld(Claim claim, LocalDate today) {
        ClaimStatus status = claim.getStatus();
        boolean bound = claim.isStated();
        return status.isOpen() && !bound && hasRetiredBy(today);
    }

    /** Whether the claim counts toward the person's claimed on the sheet's today: as
     *  {@link #countsLive}. */
    public boolean countsClaimed(Claim claim, LocalDate today) {
        ClaimStatus status = claim.getStatus();
        if (!status.counts()) {
            return false;
        }
        return !(status.isOpen() && !claim.isStated() && hasRetiredBy(today));
    }

    /** Whether the sheet's today has reached the person's retirement date. */
    public boolean hasRetiredBy(LocalDate today) {
        return retiredFrom != null && today != null && !today.isBefore(retiredFrom);
    }

    public boolean isRetired() { return retiredFrom != null; }

    /** Whether a claim on this date is refused: the person is retired from an earlier date, or the
     *  date falls after the from and before the to of a past retirement. */
    public boolean isRetiredOn(LocalDate date) {
        return (retiredFrom != null && date.isAfter(retiredFrom))
                || retirements.stream().anyMatch(r -> r.refuses(date));
    }

    /** The person's past retirements, by from-date then as kept. */
    public List<PersonRetirement> getRetirements() {
        return retirements.stream().sorted(Comparator.comparing(PersonRetirement::getFromDate)
                .thenComparing(PersonRetirement::getToDate)
                .thenComparing(PersonRetirement::getId, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    /** Unretires the person on the sheet's today: their retirement is kept as a past one, from its
     *  date to today, and they are no longer retired. */
    public void unretire(LocalDate today) {
        retirements.add(new PersonRetirement(retiredFrom, today));
        this.retiredFrom = null;
        this.retiredRecordedOn = today;
    }

    /** The person's snapshot lines, oldest first. */
    public List<PersonSnapshot> getSnapshots() {
        return snapshots.stream().sorted(Comparator.comparing(PersonSnapshot::getId,
                Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    /** Keeps a snapshot line: the day being left and the due-total then (null: n/a). */
    public void addSnapshot(LocalDate dayLeft, java.math.BigDecimal dueTotal) {
        snapshots.add(new PersonSnapshot(dayLeft, dueTotal));
    }
}
