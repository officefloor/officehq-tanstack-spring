package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OrderColumn;
import org.hibernate.annotations.OptimisticLock;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A person kept on a sheet. A person merged into another is kept, hidden from every query of the
 * sheet, until the merge is undone.
 */
@Entity
@Table(name = "person")
@org.hibernate.annotations.SQLRestriction("merged_into is null")
public class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false)
    private String name;

    /** The name as compared for uniqueness on the sheet: trimmed and lower-cased. */
    @Column(name = "name_key", nullable = false)
    private String nameKey;

    /** The first grade the person was given: in force from the beginning of time. */
    @Column(name = "grade", nullable = false)
    private Grade grade;

    /** The grades recorded since, each in force from its from-date. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_grade", joinColumns = @JoinColumn(name = "person_id"))
    @MapKeyColumn(name = "from_date")
    @Column(name = "grade", nullable = false)
    private Map<LocalDate, Grade> gradesFrom = new HashMap<>();

    /** The date the person is retired from; null when not retired. Set at all, they count as retired. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The sheet's today when the person was retired; null: counts from the beginning of time. */
    @Column(name = "retired_on")
    private LocalDate retiredOn;

    /** The person's past retirements, in the order they were unretired. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_retirement", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "pos")
    private List<PersonRetirement> pastRetirements = new ArrayList<>();

    /** The sheet's today when the person was added; null when not kept (added before it was). */
    @Column(name = "added_on")
    private LocalDate addedOn;

    /**
     * The person's holds, in the order they were put on. While a hold covers a claim's date, that
     * claim, if OPEN or PENDING and not bound by a statement, counts in no live total. Adding one
     * does not make an open editor of the person stale.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_hold", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "pos")
    @OptimisticLock(excluded = true)
    private List<PersonHold> holds = new ArrayList<>();

    /**
     * The person's own terms in days in force from the beginning of time; null: none. Terms in force
     * fix the due-by of claims created later.
     */
    @Column(name = "terms")
    private Integer terms;

    /** The person's own terms recorded since, each in force from its from-date (null terms: none). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_terms", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonTerms> termsFrom = new ArrayList<>();

    /** The person's contact, trimmed and lower-cased; null: none. Unique on the sheet. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags: trimmed, lower case, without repeats, sorted and comma separated; null for none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The sheet the person was transferred from (their latest transfer); null: not transferred. */
    @Column(name = "origin_sheet")
    private String originSheet;

    /**
     * The person's place in the sheet's list, lowest first. Only the order counts: the shown position
     * is the place in the list, counting from 1. Moving does not make an open editor stale.
     */
    @Column(name = "list_position", nullable = false)
    @OptimisticLock(excluded = true)
    private int position;

    /** The reason the person is flagged; null: never flagged. Setting a flag does not make an open editor stale. */
    @Column(name = "flag_reason", length = 200)
    @OptimisticLock(excluded = true)
    private String flagReason;

    /** The last day of the sheet's today the flag is in force. */
    @Column(name = "flag_until")
    @OptimisticLock(excluded = true)
    private LocalDate flagUntil;

    /**
     * The user name who may approve or reject the person's PENDING claims as a steward may; null: none.
     * Setting it does not make an open editor stale.
     */
    @Column(name = "approver", length = 100)
    @OptimisticLock(excluded = true)
    private String approver;

    /** The person this person was merged into while the merge can be undone; null: on the sheet. */
    @Column(name = "merged_into")
    private Long mergedInto;

    /** Raised on each save; an edit names the version it loaded. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Person() {
    }

    public Person(String sheetId, String name, Grade grade) {
        this.sheetId = sheetId;
        setName(name);
        this.grade = grade;
    }

    /**
     * A copy of the person for another sheet (a clone of their sheet): their name, every grade they
     * were given (each with its from-date), terms, contact, origin, place in the list, the day they
     * were added, their holds and retirements, past and present. Their aliases, patrons and claims
     * are copied by the caller.
     */
    public Person copyTo(String sheet) {
        Person p = new Person(sheet, name, grade);
        p.gradesFrom.putAll(gradesFrom);
        p.retiredFrom = retiredFrom;
        p.retiredOn = retiredOn;
        for (PersonRetirement r : pastRetirements) {
            p.pastRetirements.add(new PersonRetirement(r.getFrom(), r.getTo(), r.getRetiredOn()));
        }
        p.addedOn = addedOn;
        for (PersonHold h : holds) {
            p.holds.add(new PersonHold(h.getFrom(), h.getTo(), h.getSetOn()));
        }
        p.terms = terms;
        for (PersonTerms t : termsFrom) {
            p.termsFrom.add(new PersonTerms(t.getFrom(), t.getTerms()));
        }
        p.contact = contact;
        p.tags = tags;
        p.originSheet = originSheet;
        p.position = position;
        p.flagReason = flagReason;
        p.flagUntil = flagUntil;
        p.approver = approver;
        return p;
    }

    public Long getId() {
        return id;
    }

    public long getVersion() {
        return version;
    }

    /** The person's place in the sheet's list (only the order counts). */
    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    /** The sheet the person was transferred from; null when they were not transferred here. */
    public String getOriginSheet() {
        return originSheet;
    }

    public void setOriginSheet(String originSheet) {
        this.originSheet = originSheet;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getName() {
        return name;
    }

    /** Sets the name, stored with its surrounding spaces removed. */
    public void setName(String name) {
        this.name = name.strip();
        this.nameKey = keyOf(name);
    }

    /**
     * Hides the person as merged into another: they leave the sheet (their name and contact free for
     * others) but are kept so the merge can be undone.
     */
    public void hideAsMergedInto(Long intoId) {
        this.mergedInto = intoId;
        this.nameKey = "\u0000merged:" + id;
        this.contact = null;
    }

    /** Brings a person hidden by a merge back to the sheet at the position. */
    public void restoreFromMerge(int position) {
        this.mergedInto = null;
        this.nameKey = keyOf(name);
        this.position = position;
    }

    /** The form of a name compared for uniqueness: without surrounding spaces, ignoring case. */
    public static String keyOf(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    /** The grade in force on the date: the one recorded from the latest from-date on or before it. */
    public Grade gradeOn(LocalDate date) {
        LocalDate best = null;
        for (LocalDate from : gradesFrom.keySet()) {
            if (!from.isAfter(date) && (best == null || from.isAfter(best))) {
                best = from;
            }
        }
        return best == null ? grade : gradesFrom.get(best);
    }

    /** The first grade the person was given, in force from the beginning of time. */
    public Grade getFirstGrade() {
        return grade;
    }

    /** The grades recorded since the first, by the date each is in force from. */
    public Map<LocalDate, Grade> getGradesFrom() {
        return Collections.unmodifiableMap(gradesFrom);
    }

    /** Records the grade from the date, replacing one recorded from the same date. */
    public void setGradeFrom(Grade grade, LocalDate from) {
        gradesFrom.put(from, grade);
    }

    /**
     * Makes every grade recorded for the person that is {@code from} (the first grade and each
     * dated one) {@code into} instead: a retroactive grade merge.
     */
    public void replaceGrade(Grade from, Grade into) {
        if (grade == from) {
            grade = into;
        }
        gradesFrom.replaceAll((date, g) -> g == from ? into : g);
    }

    /** The person's own terms in days in force from the beginning of time; null when they have none. */
    public Integer getTerms() {
        return terms;
    }

    /** Records the person's own terms (null: none) from the beginning of time, keeping the dated ones. */
    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    /** The person's own terms recorded since the beginning of time, each from its from-date. */
    public List<PersonTerms> getTermsFrom() {
        return Collections.unmodifiableList(termsFrom);
    }

    /** Records the person's own terms (null: none) from the date, replacing those recorded from the same date. */
    public void setTermsFrom(Integer terms, LocalDate from) {
        termsFrom.removeIf(t -> t.getFrom().equals(from));
        termsFrom.add(new PersonTerms(from, terms));
    }

    /**
     * The person's own terms in force on the date: those recorded from the latest from-date on or
     * before it, else those from the beginning of time; null when none are in force.
     */
    public Integer termsOn(LocalDate date) {
        PersonTerms best = null;
        for (PersonTerms t : termsFrom) {
            if (!t.getFrom().isAfter(date) && (best == null || t.getFrom().isAfter(best.getFrom()))) {
                best = t;
            }
        }
        return best == null ? terms : best.getTerms();
    }

    /** The person's contact; null when they have none. */
    public String getContact() {
        return contact;
    }

    /** The person's tags, sorted; empty for none. */
    public List<String> getTags() {
        return tags == null ? List.of() : List.of(tags.split(","));
    }

    /** Sets the person's tags from a comma separated text (blank: none), kept as a claim's are. */
    public void setTags(String text) {
        List<String> t = net.officefloor.hq.app.claim.Claim.normalTags(text);
        this.tags = t.isEmpty() ? null : String.join(",", t);
    }

    /** Sets the contact, stored as {@link #contactOf}: blank is none. */
    public void setContact(String contact) {
        this.contact = contactOf(contact);
    }

    /** A contact as stored: without surrounding spaces, lower-cased; null when blank or absent. */
    public static String contactOf(String contact) {
        if (contact == null || contact.isBlank()) {
            return null;
        }
        return contact.strip().toLowerCase(Locale.ROOT);
    }

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    public boolean isRetired() {
        return retiredFrom != null;
    }

    /**
     * Whether the person's retirement date is reached on the day: from then on their OPEN and
     * PENDING claims not bound by a statement count in no live total.
     */
    public boolean isRetiredOn(LocalDate today) {
        return retiredFrom != null && !today.isBefore(retiredFrom);
    }

    public void retire(LocalDate from) {
        this.retiredFrom = from;
    }

    /** Retires the person from the date, on the sheet's today. */
    public void retire(LocalDate from, LocalDate today) {
        this.retiredFrom = from;
        this.retiredOn = today;
    }

    /** The person's past retirements, in the order they were unretired. */
    public List<PersonRetirement> getPastRetirements() {
        return Collections.unmodifiableList(pastRetirements);
    }

    /** Unretires the person on the sheet's today, keeping the retirement as a past one. */
    public void unretire(LocalDate today) {
        if (retiredFrom == null) {
            throw new PersonUnretireRefusedException(name);
        }
        pastRetirements.add(new PersonRetirement(retiredFrom, today, retiredOn));
        this.retiredFrom = null;
        this.retiredOn = null;
    }

    /**
     * Whether, as the person stood at the end of {@code asOf} (only a retirement made while the
     * sheet's today was on or before it counts), their retirement date is reached on that date.
     */
    public boolean isRetiredAsOf(LocalDate asOf) {
        return (isRetiredOn(asOf) && (retiredOn == null || !retiredOn.isAfter(asOf)))
                || pastRetirements.stream().anyMatch(r -> r.retiredAsOf(asOf));
    }

    /** Whether one of the holds put on while the sheet's today was on or before {@code asOf} covers the date. */
    public boolean isHeldOnAsOf(LocalDate date, LocalDate asOf) {
        return holds.stream().anyMatch(h -> h.putOnBy(asOf) && h.covers(date));
    }

    public LocalDate getAddedOn() {
        return addedOn;
    }

    public void setAddedOn(LocalDate addedOn) {
        this.addedOn = addedOn;
    }

    /** Whether the person had been added while the sheet's today was on or before the date. */
    public boolean existedAsOf(LocalDate asOf) {
        return addedOn == null || !addedOn.isAfter(asOf);
    }

    /** Whether the person has any hold. */
    public boolean isHeld() {
        return !holds.isEmpty();
    }

    public List<PersonHold> getHolds() {
        return Collections.unmodifiableList(holds);
    }

    /** Adds a hold. */
    public void hold(PersonHold hold) {
        holds.add(hold);
    }

    /** Whether one of the person's holds covers the date. */
    public boolean isHeldOn(LocalDate date) {
        return holds.stream().anyMatch(h -> h.covers(date));
    }

    /**
     * Refuses a claim dated after the person's retirement date, or after the from and before the to
     * of a past retirement.
     */
    public void requireClaimable(LocalDate date) {
        if (retiredFrom != null && date.isAfter(retiredFrom)) {
            throw new PersonRetiredException(name, retiredFrom, date);
        }
        for (PersonRetirement r : pastRetirements) {
            if (r.refuses(date)) {
                throw new PersonRetiredException(name, r.getFrom(), date);
            }
        }
    }

    /** The user who may approve or reject the person's PENDING claims; null: none. */
    public String getApprover() {
        return approver;
    }

    /** Sets (null: clears) the user who may approve or reject the person's PENDING claims. */
    public void setApprover(String approver) {
        this.approver = approver;
    }

    /** Whether the user is the person's approver. */
    public boolean approvedBy(String user) {
        return approver != null && user != null && approver.equals(user.strip());
    }

    /** Flags the person with a reason until a date (inclusive), replacing any flag before. */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    /** The flag's reason when the flag is in force on the date (on or before its until-date); else null. */
    public String flagOn(LocalDate today) {
        return flagReason != null && flagUntil != null && !today.isAfter(flagUntil) ? flagReason : null;
    }

    public LocalDate getFlagUntil() {
        return flagUntil;
    }
}
