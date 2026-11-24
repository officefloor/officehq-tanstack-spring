package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.history.HistoryListener;

/** A person on a sheet: a name and a dated grade (A, B or C). */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "person")
public class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false)
    private String name;

    /** The first grade the person was given: in force from the beginning of time. */
    @Column(name = "grade", nullable = false)
    private String grade;

    /** The grades given later, each in force from its from-date. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_grade", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonGrade> grades = new ArrayList<>();

    /** The date the person is retired from, or null while not retired. A date set means retired at
     *  once, whatever the date; claims dated after it are refused. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The person's past retirements, each from its from-date to the day they were unretired, in
     *  the order they ended. Claims dated strictly within one are refused. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_past_retirement", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "seq")
    private List<PersonPastRetirement> pastRetirements = new ArrayList<>();

    /** The person's holds, in the order they were made. A hold in force on the sheet's today
     *  takes the person's cut in the pools (spread over the others); it takes nothing out of any total. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_hold", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "seq")
    private List<PersonHold> holds = new ArrayList<>();

    /** The person's aliases: other names the person is found by, each trimmed. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_alias", joinColumns = @JoinColumn(name = "person_id"))
    @Column(name = "alias", nullable = false)
    private java.util.Set<String> aliases = new java.util.HashSet<>();

    /** The person's own terms in days from the beginning of time, or null when they have none of
     *  their own then. */
    @Column(name = "terms")
    private Integer terms;

    /** The person's own terms recorded later, each in force from its from-date (null terms: none). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_terms", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonTerms> datedTerms = new ArrayList<>();

    /** The person's contact, trimmed and lower-cased, or null when they have none. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags: trimmed, lower-cased, without repeats, sorted and comma separated; null for none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The sheet the person was transferred from, or null when they were not transferred in. */
    @Column(name = "origin_sheet")
    private String originSheet;

    /** The sheet's today when the person arrived by a transfer, or null when they did not. */
    @Column(name = "arrived_on")
    private java.time.LocalDate arrivedOn;

    /** The reason a steward flagged the person, or null when they were never flagged. */
    @Column(name = "flag_reason", length = 1000)
    private String flagReason;

    /** The last day (by the sheet's today) the flag is in force, or null when never flagged. */
    @Column(name = "flag_until")
    private LocalDate flagUntil;

    /** The user who may approve or reject the person's PENDING claims as a steward may, or null. */
    @Column(name = "approver", length = 200)
    private String approver;

    /** The person's place in the sheet's list: the list runs by position, lowest first. */
    @Column(name = "position", nullable = false)
    private long position;

    /** Bumped on every save; an edit made from an older version is refused. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Person() {
    }

    public Person(String sheetId, String name, String grade) {
        this.sheetId = sheetId;
        this.name = name;
        this.grade = grade;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /** The grade in force on a day: the one with the latest from-date on or before it, else the
     *  first grade the person was given. */
    public String gradeOn(LocalDate day) {
        PersonGrade best = null;
        for (PersonGrade g : grades) {
            if (day != null && !g.getFromDate().isAfter(day)
                    && (best == null || g.getFromDate().isAfter(best.getFromDate()))) {
                best = g;
            }
        }
        return best == null ? grade : best.getGrade();
    }

    /** Every grade the person has held, earliest first: the first one (from the start, a null
     *  from-date) then each recorded later grade by its from-date. */
    public List<PersonGrade> gradeHistory() {
        List<PersonGrade> all = new ArrayList<>();
        all.add(new PersonGrade(null, grade));
        grades.stream().sorted(java.util.Comparator.comparing(PersonGrade::getFromDate)).forEach(all::add);
        return all;
    }

    /** Every grade record of the person on one grade becomes another (the first grade and each
     *  dated one alike); answers whether any changed. */
    public boolean regrade(String from, String into) {
        boolean changed = false;
        if (from.equals(grade)) {
            grade = into;
            changed = true;
        }
        for (int i = 0; i < grades.size(); i++) {
            PersonGrade g = grades.get(i);
            if (from.equals(g.getGrade())) {
                grades.set(i, new PersonGrade(g.getFromDate(), into));
                changed = true;
            }
        }
        return changed;
    }

    /** Record a grade from a date, replacing any already recorded from that same date. */
    public void setGradeFrom(LocalDate from, String grade) {
        grades.removeIf(g -> g.getFromDate().equals(from));
        grades.add(new PersonGrade(from, grade));
    }

    /** The person's aliases, sorted as names are compared (ignoring case). */
    public List<String> getAliases() {
        return aliases.stream().sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(java.util.Comparator.naturalOrder())).toList();
    }

    public void addAlias(String alias) {
        aliases.add(alias);
    }

    public void removeAlias(String alias) {
        aliases.remove(alias);
    }

    /** Restore the person as they were ({@code was}, the same person kept when they were merged
     *  away): their grades, retirements, aliases, terms, tags, origin, flag and approver. Their
     *  holds and contact, dropped by the merge, stay dropped. */
    public void restoreFrom(Person was) {
        this.name = was.name;
        this.grade = was.grade;
        this.grades.clear();
        this.grades.addAll(was.grades);
        this.retiredFrom = was.retiredFrom;
        this.pastRetirements.clear();
        this.pastRetirements.addAll(was.pastRetirements);
        this.aliases.clear();
        this.aliases.addAll(was.aliases);
        this.terms = was.terms;
        this.datedTerms.clear();
        this.datedTerms.addAll(was.datedTerms);
        this.tags = was.tags;
        this.originSheet = was.originSheet;
        this.arrivedOn = was.arrivedOn;
        this.flagReason = was.flagReason;
        this.flagUntil = was.flagUntil;
        this.approver = was.approver;
    }

    /** Whether the person has this alias, ignoring case. */
    public boolean hasAlias(String alias) {
        return aliases.stream().anyMatch(a -> a.equalsIgnoreCase(alias));
    }

    /** The person's own terms from the beginning of time (null: none). */
    public Integer getTerms() {
        return terms;
    }

    /** Record the person's own terms from the beginning of time (null: none), keeping those
     *  recorded from later dates. */
    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    /** The person's own terms in force on a day: those with the latest from-date on or before it,
     *  else those from the beginning of time; null when they have none of their own then. */
    public Integer termsOn(LocalDate day) {
        PersonTerms best = null;
        for (PersonTerms t : datedTerms) {
            if (day != null && !t.getFromDate().isAfter(day)
                    && (best == null || t.getFromDate().isAfter(best.getFromDate()))) {
                best = t;
            }
        }
        return best == null ? terms : best.getTerms();
    }

    /** The person's own terms recorded from later dates, earliest first. */
    public List<PersonTerms> datedTerms() {
        return datedTerms.stream().sorted(java.util.Comparator.comparing(PersonTerms::getFromDate)).toList();
    }

    /** Record the person's own terms (null: none) from a date, replacing any already recorded
     *  from that same date. */
    public void setTermsFrom(LocalDate from, Integer terms) {
        datedTerms.removeIf(t -> t.getFromDate().equals(from));
        datedTerms.add(new PersonTerms(from, terms));
    }

    public String getOriginSheet() {
        return originSheet;
    }

    public void setOriginSheet(String originSheet) {
        this.originSheet = originSheet;
    }

    public java.time.LocalDate getArrivedOn() {
        return arrivedOn;
    }

    public void setArrivedOn(java.time.LocalDate arrivedOn) {
        this.arrivedOn = arrivedOn;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    /** List order: by position, then by id (the order added). */
    public static final java.util.Comparator<Person> LIST_ORDER =
            java.util.Comparator.comparingLong(Person::getPosition).thenComparing(Person::getId);

    public long getPosition() {
        return position;
    }

    public void setPosition(long position) {
        this.position = position;
    }

    public long getVersion() {
        return version;
    }

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    public void setRetiredFrom(LocalDate retiredFrom) {
        this.retiredFrom = retiredFrom;
    }

    public boolean isRetired() {
        return retiredFrom != null;
    }

    /** The person's past retirements, in the order they ended. */
    public List<PersonPastRetirement> getPastRetirements() {
        return List.copyOf(pastRetirements);
    }

    public void addPastRetirement(PersonPastRetirement past) {
        pastRetirements.add(past);
    }

    /** End the retirement on {@code on}: it is kept as a past retirement and the person is no longer
     *  retired. */
    public void unretire(LocalDate on) {
        pastRetirements.add(new PersonPastRetirement(retiredFrom, on));
        retiredFrom = null;
    }

    /** Whether a claim dated {@code date} is allowed: not after the retirement date, nor after the
     *  from-date and before the to-date of a past retirement. */
    public boolean acceptsClaimOn(LocalDate date) {
        return (retiredFrom == null || !date.isAfter(retiredFrom))
                && pastRetirements.stream().noneMatch(r -> r.refuses(date));
    }

    /** Whether the person has any hold. */
    public boolean isHeld() {
        return !holds.isEmpty();
    }

    /** The person's holds, in the order they were made. */
    public List<PersonHold> getHolds() {
        return List.copyOf(holds);
    }

    public void addHold(PersonHold hold) {
        holds.add(hold);
    }

    /** Whether a day falls within any of the person's holds. */
    public boolean heldOn(LocalDate day) {
        return holds.stream().anyMatch(h -> h.covers(day));
    }

    /** Whether the person's retirement date is reached on {@code today}: retired, and the day on or
     *  after the retirement date. */
    public boolean retiredOn(LocalDate today) {
        return retiredFrom != null && today != null && !today.isBefore(retiredFrom);
    }

    /** Whether an open claim, not bound by a statement, is left out of the live totals on
     *  {@code today}: the person's retirement date is reached. A hold (the person's or the claim's)
     *  leaves nothing out of the totals; it only takes the person's cut in the pools. */
    public boolean leavesOut(Claim claim, LocalDate today) {
        return retiredOn(today);
    }

    /** Whether this person's claim counts toward live totals on {@code today}: OPEN, PENDING and
     *  SETTLED do, except an open (OPEN or PENDING) claim not bound by a statement whose person's retirement
     *  date is reached. */
    public boolean counts(Claim claim, LocalDate today) {
        ClaimStatus status = claim.getStatus();
        if (!status.counts()) {
            return false;
        }
        boolean bound = claim.isStated();
        return !(status.isOpen() && !bound && leavesOut(claim, today));
    }

    /** Whether this person's claim counts toward their claimed (and the sheet's claimed-total) on
     *  {@code today}: as {@link #counts} (a hold takes nothing out of either). */
    public boolean countsInClaimed(Claim claim, LocalDate today) {
        ClaimStatus status = claim.getStatus();
        if (!status.counts()) {
            return false;
        }
        return !(status.isOpen() && !claim.isStated() && retiredOn(today));
    }

    /** The user who may approve or reject the person's PENDING claims, or null when none. */
    public String getApprover() {
        return approver;
    }

    /** Set (null or blank: clear) the user who may approve or reject the person's PENDING claims. */
    public void setApprover(String approver) {
        this.approver = approver == null || approver.isBlank() ? null : approver.trim();
    }

    /** Flag the person with a reason until a date (inclusive), replacing any earlier flag. */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    /** The flag's reason while it is in force on {@code today} (on or before its until date),
     *  else null. */
    public String flagOn(LocalDate today) {
        return flagReason != null && flagUntil != null && today != null && !today.isAfter(flagUntil)
                ? flagReason : null;
    }

    /** Whether the person is flagged on {@code today}: only a steward may then open their claims. */
    public boolean flaggedOn(LocalDate today) {
        return flagOn(today) != null;
    }
}
