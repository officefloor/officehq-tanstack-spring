package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** A person on a sheet, with a name and a dated grade (A, B or C): each grade they hold from a
 *  date, the first from the beginning of time. */
@Entity
@Table(name = "person")
public class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(nullable = false)
    private String name;

    /** The name as compared for uniqueness on the sheet: trimmed and lower-cased. */
    @Column(name = "name_key", nullable = false)
    private String nameKey;

    /** The grades the person holds, each from a date; the first given is from the beginning of time (null). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_grade", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonGrade> grades = new ArrayList<>();

    /** The person's own terms in days; null when they have none (their grade's, else the sheet's, apply). */
    @Column(name = "terms")
    private Integer terms;

    /** The person's own terms held from a date, each replacing the earlier ones from then on. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_terms", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonTerms> datedTerms = new ArrayList<>();

    /** The person's contact: trimmed and lower-cased; null when they have none. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags, sorted and comma separated (no spaces); null when none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The person's place in the sheet's list: people are listed by it (then by id). */
    @Column(name = "list_position", nullable = false)
    private int listPosition;

    /** Raised on every save; an editor's save must name the version it loaded. */
    @Version
    @Column(nullable = false)
    private long version;

    /** The date the person is retired from; null when not retired. Set at all, they count as retired. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The person's holds over time: while one is in force on the sheet's today the person gets no cut
     *  of a pool (their share is spread over the others); their claims still count in every total. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_hold", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonHold> holds = new ArrayList<>();

    /** Other names the person is known by. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_alias", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonAlias> aliases = new ArrayList<>();

    /** The person's past retirements: each from its from-date to the day they were unretired. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_retirement", joinColumns = @JoinColumn(name = "person_id"))
    private List<PersonRetirement> pastRetirements = new ArrayList<>();

    /** The sheet the person was transferred from; null when they were not transferred in. */
    @Column(name = "origin_sheet")
    private String originSheet;

    /** The sheet-today the person arrived on this sheet by a transfer; null when not transferred in. */
    @Column(name = "arrived_on")
    private java.time.LocalDate arrivedOn;

    /** The reason a steward flagged the person; null when never flagged. */
    @Column(name = "flag_reason", length = 200)
    private String flagReason;

    /** The last day (inclusive) the flag is in force; null when never flagged. */
    @Column(name = "flag_until")
    private LocalDate flagUntil;

    /** The user named as the person's approver; null when none is named. */
    @Column(name = "approver", length = 200)
    private String approver;

    protected Person() {
    }

    /** The user named as the person's approver; null when none is named. */
    public String getApprover() {
        return approver;
    }

    /** Name the person's approver; blank (or null) names none. */
    public void setApprover(String user) {
        this.approver = user == null || user.isBlank() ? null : user.trim();
    }

    /** Whether the user is the person's named approver. */
    public boolean isApprover(String user) {
        return approver != null && user != null && approver.equals(user.trim());
    }

    /** Flag the person with a reason until a date (inclusive), replacing any earlier flag. */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    /** The flag's reason when it is in force on the date (on or before its until-date); else null. */
    public String flagOn(LocalDate date) {
        if (flagReason == null || flagUntil == null || date == null || date.isAfter(flagUntil)) {
            return null;
        }
        return flagReason;
    }

    /** Whether a flag is in force on the date. */
    public boolean isFlaggedOn(LocalDate date) {
        return flagOn(date) != null;
    }

    public String getOriginSheet() {
        return originSheet;
    }

    public java.time.LocalDate getArrivedOn() {
        return arrivedOn;
    }

    /** Records the sheet-today the person arrived on this sheet by a transfer. */
    public void setArrivedOn(java.time.LocalDate arrivedOn) {
        this.arrivedOn = arrivedOn;
    }

    public Person(String sheetId, String name, String grade) {
        this.sheetId = sheetId;
        setName(name);
        this.grades.add(new PersonGrade(null, grade));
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

    /** Sets the name, stored without the spaces before and after it. */
    public void setName(String name) {
        this.name = name.trim();
        this.nameKey = keyOf(name);
    }

    /** The key a name is compared by for uniqueness: trimmed and lower-cased. */
    public static String keyOf(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    /** The grade in force on the date: the one with the latest from-date on or before it; null when none. */
    public String gradeOn(LocalDate date) {
        PersonGrade best = null;
        for (PersonGrade g : grades) {
            if (g.getFrom() != null && g.getFrom().isAfter(date)) {
                continue;
            }
            if (best == null || best.getFrom() == null || (g.getFrom() != null && g.getFrom().isAfter(best.getFrom()))) {
                best = g;
            }
        }
        return best == null ? null : best.getGrade();
    }

    /** The grades the person holds, by from-date (the one from the beginning of time first). */
    public List<PersonGrade> getGrades() {
        return grades.stream().sorted(Comparator.comparing(PersonGrade::getFrom,
                Comparator.nullsFirst(Comparator.naturalOrder()))).toList();
    }

    public Integer getTerms() {
        return terms;
    }

    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    /** The person's own terms in force on the date: those with the latest from-date on or before it,
     *  else those from the beginning of time; null when none (their grade's, else the sheet's, apply). */
    public Integer termsOn(LocalDate date) {
        PersonTerms best = null;
        for (PersonTerms t : datedTerms) {
            if (!t.getFrom().isAfter(date) && (best == null || t.getFrom().isAfter(best.getFrom()))) {
                best = t;
            }
        }
        return best == null ? terms : best.getTerms();
    }

    /** The person's own terms held from a date, by from-date. */
    public List<PersonTerms> getDatedTerms() {
        return datedTerms.stream().sorted(Comparator.comparing(PersonTerms::getFrom)).toList();
    }

    /** Records terms (null: none) from a date, replacing any held from that same date; whether anything changed. */
    public boolean setTermsFrom(LocalDate from, Integer days) {
        boolean same = datedTerms.stream().anyMatch(t -> t.getFrom().equals(from) && Objects.equals(t.getTerms(), days));
        if (same) {
            return false;
        }
        datedTerms.removeIf(t -> t.getFrom().equals(from));
        datedTerms.add(new PersonTerms(from, days));
        return true;
    }

    public String getContact() {
        return contact;
    }

    /** Sets the contact, stored trimmed and lower-cased; blank (or null) is none. */
    public void setContact(String contact) {
        this.contact = contactOf(contact);
    }

    /** A contact as stored: trimmed and lower-cased; null when blank. */
    public static String contactOf(String contact) {
        return contact == null || contact.isBlank() ? null : contact.trim().toLowerCase(Locale.ROOT);
    }

    /** The person's tags, sorted; empty when none. */
    public List<String> getTags() {
        return net.officefloor.hq.app.claim.Claim.tagsOf(tags);
    }

    /** Set the person's tags (comma separated: trimmed, lower-cased, blanks and repeats dropped; blank: none). */
    public void setTags(String tags) {
        List<String> list = net.officefloor.hq.app.claim.Claim.tagsOf(tags);
        this.tags = list.isEmpty() ? null : String.join(",", list);
    }

    public int getListPosition() {
        return listPosition;
    }

    public void setListPosition(int listPosition) {
        this.listPosition = listPosition;
    }

    public long getVersion() {
        return version;
    }

    /** Records the grade from a date (null: from the beginning of time), replacing any grade held from that same date. */
    public void setGradeFrom(LocalDate from, String grade) {
        grades.removeIf(g -> Objects.equals(g.getFrom(), from));
        grades.add(new PersonGrade(from, grade));
    }

    /** Every grade record held on `from` becomes `into`, whatever its date (a retroactive grade merge);
     *  whether any record changed. */
    public boolean replaceGrade(String from, String into) {
        List<PersonGrade> kept = new ArrayList<>();
        boolean changed = false;
        for (PersonGrade g : grades) {
            if (from.equals(g.getGrade())) {
                kept.add(new PersonGrade(g.getFrom(), into));
                changed = true;
            } else {
                kept.add(g);
            }
        }
        if (changed) {
            grades.clear();
            grades.addAll(kept);
        }
        return changed;
    }

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    public boolean isRetired() {
        return retiredFrom != null;
    }

    /** Whether the person's retirement date has been reached on the date (it is on or after it). */
    public boolean isRetiredOn(LocalDate date) {
        return retiredFrom != null && date != null && !date.isBefore(retiredFrom);
    }

    /** Whether the person has any hold at all. */
    public boolean isHeld() {
        return !holds.isEmpty();
    }

    /** Whether a hold of the person covers the date. */
    public boolean isHeldOn(LocalDate date) {
        return holds.stream().anyMatch(h -> h.covers(date));
    }

    /** The person's holds, by from-date (one from the beginning of time first). */
    public List<PersonHold> getHolds() {
        return holds.stream().sorted(Comparator.comparing(PersonHold::getFrom,
                Comparator.nullsFirst(Comparator.naturalOrder()))).toList();
    }

    /** Adds a hold from a date to an optional to-date. */
    public void addHold(LocalDate from, LocalDate to) {
        holds.add(new PersonHold(from, to));
    }

    /** The person's aliases, sorted as names are compared (by key, then as entered). */
    public List<String> getAliases() {
        return aliases.stream().sorted(Comparator.comparing(PersonAlias::getAliasKey)
                .thenComparing(PersonAlias::getAlias)).map(PersonAlias::getAlias).toList();
    }

    /** Adds an alias, kept trimmed. */
    public void addAlias(String alias) {
        aliases.add(new PersonAlias(alias));
    }

    /** Removes the alias last added with exactly this text, if any; whether one was removed. */
    public boolean removeAlias(String alias) {
        for (int i = aliases.size() - 1; i >= 0; i--) {
            if (aliases.get(i).getAlias().equals(alias.trim())) {
                aliases.remove(i);
                return true;
            }
        }
        return false;
    }

    /** The keys the person is known by: their name's and each alias's (compared as names are). */
    public java.util.Set<String> keys() {
        java.util.Set<String> keys = new java.util.HashSet<>();
        keys.add(nameKey);
        aliases.forEach(a -> keys.add(a.getAliasKey()));
        return keys;
    }

    /** The aliases as entered, in the order they were added. */
    public List<String> getAliasesAsAdded() {
        return aliases.stream().map(PersonAlias::getAlias).toList();
    }

    public void retire(LocalDate from) {
        this.retiredFrom = from;
    }

    /** Unretires the person on a date: they are no longer retired, and the retirement is kept as a
     *  past one from its from-date to that date. Refused when they are not retired. */
    public void unretire(LocalDate on) {
        if (retiredFrom == null) {
            throw new PersonNotRetiredException(name);
        }
        pastRetirements.add(new PersonRetirement(retiredFrom, on));
        this.retiredFrom = null;
    }

    /** The person's past retirements, by from-date then to-date. */
    public List<PersonRetirement> getPastRetirements() {
        return pastRetirements.stream().sorted(Comparator.comparing(PersonRetirement::getFrom)
                .thenComparing(PersonRetirement::getTo)).toList();
    }

    /** Refuses a claim dated after the person's retirement date, or after the from-date and before the
     *  to-date of a past retirement; any other date is allowed. */
    public void requireClaimable(LocalDate date) {
        if (retiredFrom != null && date.isAfter(retiredFrom)) {
            throw new PersonRetiredException(name, retiredFrom, date);
        }
        for (PersonRetirement r : pastRetirements) {
            if (r.excludes(date)) {
                throw new PersonRetiredException(name, r.getFrom(), date);
            }
        }
    }

    /** A copy of the person for another sheet: their name, every grade (with its from-date), terms,
     *  contact and aliases; no holds. It records this sheet as the one they came from. */
    public Person transferTo(String toSheetId) {
        Person p = new Person();
        p.sheetId = toSheetId;
        p.originSheet = sheetId;
        p.setName(name);
        for (PersonGrade g : grades) {
            p.grades.add(new PersonGrade(g.getFrom(), g.getGrade()));
        }
        p.terms = terms;
        for (PersonTerms t : datedTerms) {
            p.datedTerms.add(new PersonTerms(t.getFrom(), t.getTerms()));
        }
        p.contact = contact;
        p.tags = tags;
        for (PersonAlias a : aliases) {
            p.aliases.add(new PersonAlias(a.getAlias()));
        }
        return p;
    }

    /** A copy of the person for a clone of their sheet: their name, every grade (with its from-date),
     *  terms, contact, place in the list, aliases, holds, retirement (current and past) and origin. */
    public Person cloneTo(String toSheetId) {
        Person p = new Person();
        p.sheetId = toSheetId;
        p.originSheet = originSheet;
        p.arrivedOn = arrivedOn;
        p.setName(name);
        for (PersonGrade g : grades) {
            p.grades.add(new PersonGrade(g.getFrom(), g.getGrade()));
        }
        p.terms = terms;
        for (PersonTerms t : datedTerms) {
            p.datedTerms.add(new PersonTerms(t.getFrom(), t.getTerms()));
        }
        p.contact = contact;
        p.tags = tags;
        p.listPosition = listPosition;
        p.retiredFrom = retiredFrom;
        for (PersonHold h : holds) {
            p.holds.add(new PersonHold(h.getFrom(), h.getTo()));
        }
        for (PersonAlias a : aliases) {
            p.aliases.add(new PersonAlias(a.getAlias()));
        }
        for (PersonRetirement r : pastRetirements) {
            p.pastRetirements.add(new PersonRetirement(r.getFrom(), r.getTo()));
        }
        return p;
    }
}
