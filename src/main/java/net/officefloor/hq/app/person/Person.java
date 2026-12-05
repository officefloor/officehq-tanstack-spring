package net.officefloor.hq.app.person;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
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
import net.officefloor.hq.app.claim.Claim;

/** A person on a sheet: a name and a grade (A, B or C), dated: each grade applies from its from-date. */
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

    /** The name as compared for uniqueness on the sheet: trimmed and lower-cased. */
    @Column(name = "name_key", nullable = false)
    private String nameKey;

    /** The person's grades, each from its date; the first one given applies from the beginning of time. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_grade", joinColumns = @JoinColumn(name = "person_id"))
    private List<DatedGrade> grades = new ArrayList<>();

    /** The date the person is retired from; null when not retired. Set means retired at once,
     *  whatever the date; claims dated after it are refused. */
    @Column(name = "retired_from")
    private LocalDate retiredFrom;

    /** The person's past retirements, each from its from-date to the day they were unretired, in the
     *  order they ended. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_past_retirement", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "position")
    private List<PastRetirement> pastRetirements = new ArrayList<>();

    /** The person's holds, in the order they were put on: they get no cut of a pool while one is
     *  in force on the sheet's today; their claims still count in every total. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_hold", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "position")
    private List<Hold> holds = new ArrayList<>();

    /** The other names the person goes by, in the order they were added. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_alias", joinColumns = @JoinColumn(name = "person_id"))
    @OrderColumn(name = "position")
    private List<Alias> aliases = new ArrayList<>();

    /** The person's own terms (days) from the beginning of time; null when they have none. */
    @Column(name = "terms")
    private Integer terms;

    /** The person's dated own terms, each from its from-date until the next; before the earliest,
     *  {@link #terms} applies. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "person_terms", joinColumns = @JoinColumn(name = "person_id"))
    private List<DatedTerms> datedTerms = new ArrayList<>();

    /** The person's contact, trimmed and lower-cased; null when they have none. */
    @Column(name = "contact")
    private String contact;

    /** The person's tags: trimmed, lower-cased, without repeats, sorted and comma separated; null when they have none. */
    @Column(name = "tags", length = 1000)
    private String tags;

    /** The sheet the person was transferred here from; null when they were not transferred here. */
    @Column(name = "origin_sheet_id")
    private String originSheetId;

    /** The sheet's today on which the person was transferred here; null when they were not transferred here. */
    @Column(name = "arrived_on")
    private LocalDate arrivedOn;

    /** The reason a steward flagged the person; null when never flagged. */
    @Column(name = "flag_reason", length = 200)
    private String flagReason;

    /** The last day (inclusive) the person's flag is in force; null when never flagged. */
    @Column(name = "flag_until")
    private LocalDate flagUntil;

    /** The user who may approve or reject the person's PENDING claims as a steward may; null for none. */
    @Column(name = "approver", length = 200)
    private String approver;

    /** The person's place in the sheet's list: the list runs from the smallest. */
    @Column(name = "list_position", nullable = false)
    private long listPosition;

    /** Bumped on every save; an edit made against an older version is refused. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Person() {
    }

    public Person(String sheetId, String name, String grade, long listPosition) {
        this.sheetId = sheetId;
        this.listPosition = listPosition;
        setName(name);
        this.grades.add(new DatedGrade(null, grade));
    }

    /**
     * A copy of the person for another sheet: every grade (with its from-date), their terms, contact
     * and aliases; not their holds.
     */
    Person copyTo(String sheetId, long listPosition, LocalDate arrivedOn) {
        Person p = new Person();
        p.sheetId = sheetId;
        p.listPosition = listPosition;
        p.name = name;
        p.nameKey = nameKey;
        grades.forEach(g -> p.grades.add(new DatedGrade(g.getFrom(), g.getGrade())));
        aliases.forEach(a -> p.aliases.add(new Alias(a.getAlias())));
        p.terms = terms;
        datedTerms.forEach(t -> p.datedTerms.add(new DatedTerms(t.getFrom(), t.getTerms())));
        p.contact = contact;
        p.tags = tags;
        p.originSheetId = this.sheetId;
        p.arrivedOn = arrivedOn;
        return p;
    }

    /**
     * A copy of the person for a clone of their sheet: every grade (with its from-date), their terms,
     * contact, aliases, holds, retirement (current and past), place in the list and origin.
     */
    public Person cloneTo(String sheetId) {
        Person p = new Person();
        p.sheetId = sheetId;
        p.listPosition = listPosition;
        p.name = name;
        p.nameKey = nameKey;
        grades.forEach(g -> p.grades.add(new DatedGrade(g.getFrom(), g.getGrade())));
        aliases.forEach(a -> p.aliases.add(new Alias(a.getAlias())));
        holds.forEach(h -> p.holds.add(new Hold(h.getFrom(), h.getTo())));
        pastRetirements.forEach(r -> p.pastRetirements.add(new PastRetirement(r.getFrom(), r.getTo())));
        p.retiredFrom = retiredFrom;
        p.terms = terms;
        datedTerms.forEach(t -> p.datedTerms.add(new DatedTerms(t.getFrom(), t.getTerms())));
        p.contact = contact;
        p.tags = tags;
        p.originSheetId = originSheetId;
        p.flagReason = flagReason;
        p.flagUntil = flagUntil;
        p.approver = approver;
        return p;
    }

    /** The compared forms of the names the person goes by: their name, then their aliases. */
    List<String> nameKeys() {
        List<String> keys = new ArrayList<>();
        keys.add(nameKey);
        aliases.forEach(a -> keys.add(a.getAliasKey()));
        return keys;
    }

    /** The compared forms of the person's aliases. */
    public List<String> getAliasKeys() {
        return aliases.stream().map(Alias::getAliasKey).toList();
    }

    public Long getId() {
        return id;
    }

    public long getListPosition() {
        return listPosition;
    }

    public long getVersion() {
        return version;
    }

    /** The sheet the person was transferred here from; null when they were not transferred here. */
    public String getOriginSheetId() {
        return originSheetId;
    }

    /** The sheet's today on which the person was transferred here; null when they were not transferred here. */
    public LocalDate getArrivedOn() {
        return arrivedOn;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getName() {
        return name;
    }

    /** Stores the name with the spaces before and after it removed. */
    public void setName(String name) {
        this.name = name.trim();
        this.nameKey = keyOf(name);
    }

    /** The form in which names are compared: without surrounding spaces, ignoring case. */
    public static String keyOf(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    /** The person's grades, each with the date it applies from. */
    public List<DatedGrade> getGrades() {
        return List.copyOf(grades);
    }

    /** The grade in force on a date: of the grades started by then, the one with the latest from-date. */
    public String gradeOn(LocalDate date) {
        return grades.stream()
                .filter(g -> date == null ? g.getFrom() == null : g.startedBy(date))
                .max(Comparator.comparing(DatedGrade::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(DatedGrade::getGrade)
                .orElse(null);
    }

    /** Record the grade from a date (null: the beginning of time), replacing one recorded from the same date. */
    public void setGradeFrom(LocalDate from, String grade) {
        for (DatedGrade g : grades) {
            if (Objects.equals(g.getFrom(), from)) {
                g.setGrade(grade);
                return;
            }
        }
        grades.add(new DatedGrade(from, grade));
    }

    /** Every grade record on {@code from}, whatever its from-date, becomes {@code into} (a grade merge). */
    public void regrade(String from, String into) {
        for (DatedGrade g : grades) {
            if (from.equals(g.getGrade())) {
                g.setGrade(into);
            }
        }
    }

    /** The person's aliases, sorted as names are compared. */
    public List<String> getAliases() {
        return aliases.stream()
                .sorted(Comparator.comparing(Alias::getAliasKey).thenComparing(Alias::getAlias))
                .map(Alias::getAlias)
                .toList();
    }

    /** Whether the person goes by this name (in its compared form), as their name or an alias. */
    public boolean goesBy(String key) {
        return nameKey.equals(key) || aliases.stream().anyMatch(a -> a.getAliasKey().equals(key));
    }

    /** Add an alias, stored trimmed. */
    public void addAlias(String alias) {
        aliases.add(new Alias(alias));
    }

    public Integer getTerms() {
        return terms;
    }

    /** Set the person's own terms (null: none) from the beginning of time. */
    public void setTerms(Integer terms) {
        this.terms = terms;
    }

    /** The person's dated own terms, by from-date. */
    public List<DatedTerms> getDatedTerms() {
        return datedTerms.stream().sorted(Comparator.comparing(DatedTerms::getFrom)).toList();
    }

    /** Record the person's own terms (null: none) from a date (null: the beginning of time), keeping
     *  the dated ones already recorded and replacing one recorded from the same date. */
    public void setTermsFrom(LocalDate from, Integer terms) {
        if (from == null) {
            this.terms = terms;
            return;
        }
        for (DatedTerms t : datedTerms) {
            if (t.getFrom().equals(from)) {
                t.setTerms(terms);
                return;
            }
        }
        datedTerms.add(new DatedTerms(from, terms));
    }

    /** The person's own terms in force on a date (null: none): those with the latest from-date on or
     *  before it, else those from the beginning of time. A null date gives the latter. */
    public Integer termsOn(LocalDate date) {
        if (date == null) {
            return terms;
        }
        DatedTerms inForce = datedTerms.stream()
                .filter(t -> !t.getFrom().isAfter(date))
                .max(Comparator.comparing(DatedTerms::getFrom))
                .orElse(null);
        return inForce == null ? terms : inForce.getTerms();
    }

    public String getContact() {
        return contact;
    }

    public String getTags() {
        return tags;
    }

    /** Set the person's tags (comma separated; blank: none), in their stored form. */
    public void setTags(String tags) {
        this.tags = net.officefloor.hq.app.claim.Claim.tagsOf(tags);
    }

    /** Set the person's contact, in its stored form (see {@link #contactOf(String)}). */
    public void setContact(String contact) {
        this.contact = contactOf(contact);
    }

    /** A contact as stored: without surrounding spaces, lower-cased; blank (or null) is none (null). */
    public static String contactOf(String contact) {
        if (contact == null || contact.isBlank()) {
            return null;
        }
        return contact.trim().toLowerCase(Locale.ROOT);
    }

    public LocalDate getRetiredFrom() {
        return retiredFrom;
    }

    public boolean isRetired() {
        return retiredFrom != null;
    }

    /** Retire the person from this date. */
    public void retire(LocalDate from) {
        this.retiredFrom = from;
    }

    /** Unretire the person on this date: their retirement is kept as a past one, to this date. */
    public void unretire(LocalDate on) {
        pastRetirements.add(new PastRetirement(retiredFrom, on));
        this.retiredFrom = null;
    }

    public List<PastRetirement> getPastRetirements() {
        return List.copyOf(pastRetirements);
    }

    /** The user who may approve or reject the person's PENDING claims; null for none. */
    public String getApprover() {
        return approver;
    }

    /** Set the person's approver (null for none). */
    public void setApprover(String approver) {
        this.approver = approver;
    }

    /** Whether the user is the person's approver. */
    public boolean isApprover(String user) {
        return approver != null && approver.equals(user);
    }

    /** Flag the person with a reason until a date (inclusive), replacing any flag they had. */
    public void flag(String reason, LocalDate until) {
        this.flagReason = reason;
        this.flagUntil = until;
    }

    /** Whether the person's flag is in force on a date: on or before its until-date. */
    public boolean isFlaggedOn(LocalDate date) {
        return flagReason != null && flagUntil != null && date != null && !date.isAfter(flagUntil);
    }

    /** The reason of the person's flag if it is in force on a date; '' otherwise. */
    public String flagShownOn(LocalDate date) {
        return isFlaggedOn(date) ? flagReason : "";
    }

    /** Whether the person has any hold. */
    public boolean isHeld() {
        return !holds.isEmpty();
    }

    public List<Hold> getHolds() {
        return List.copyOf(holds);
    }

    /** Put a hold on the person, from a date to a date (null: open-ended). */
    public void addHold(LocalDate from, LocalDate to) {
        holds.add(new Hold(from, to));
    }

    /** Whether a claim of this person counts toward the live totals as of the sheet's today: a
     *  counting status, not deferred then, and not an open (OPEN or PENDING) claim of theirs once today
     *  has reached their retirement date, unless a statement binds it. A hold (the person's or the
     *  claim's own) does not take it out of any total; a hold only bears on the pools' cuts. */
    public boolean counts(Claim claim, LocalDate today) {
        return countsAs(claim, claim.getStatus(), today) && !claim.isDeferredOn(today);
    }

    /** Whether a claim of this person counts toward claimed (and the claimed-total) as of the sheet's
     *  today: as {@link #counts(Claim, LocalDate)}. */
    public boolean countsClaimed(Claim claim, LocalDate today) {
        return counts(claim, today);
    }

    /** Whether a claim of this person counts toward a period's figure, taken at the status it had at
     *  the period's end: as {@link #counts(Claim, LocalDate)}, but by that status (null: it was added
     *  after, and does not count). */
    public boolean countsAs(Claim claim, net.officefloor.hq.app.claim.ClaimStatus status, LocalDate today) {
        if (status == null || !status.counts()) {
            return false;
        }
        if (!claim.isStated() && claim.getDeferredUntil() != null && today != null
                && today.isBefore(claim.getDeferredUntil())) {
            return false;
        }
        if (!status.isOpen() || (claim.isStated() && status.isBound())) {
            return true;
        }
        return !isRetiredOn(today);
    }

    /** Whether the person's retirement date has been reached by the date (the sheet's today): from
     *  then their open claims, unless a statement binds them, count in no live total. */
    public boolean isRetiredOn(LocalDate today) {
        return retiredFrom != null && today != null && !today.isBefore(retiredFrom);
    }

    /** Whether a claim dated so is refused: the person is retired from an earlier date, or it falls
     *  after the from and before the to of a past retirement. */
    public boolean refusesClaimOn(LocalDate date) {
        return (retiredFrom != null && date.isAfter(retiredFrom))
                || pastRetirements.stream().anyMatch(r -> r.refuses(date));
    }

    /**
     * The person as they are, kept by a merge so it can be undone, with the claims that came from them
     * (by id, with their place in the list) and the names the person merged into was given.
     */
    MergedPerson merged(java.util.Map<Long, Long> claimOrders, List<String> givenNames) {
        return new MergedPerson(name,
                grades.stream().map(g -> new MergedPerson.Dated(g.getFrom(), g.getGrade())).toList(),
                terms,
                datedTerms.stream().map(t -> new MergedPerson.Dated(t.getFrom(),
                        t.getTerms() == null ? null : String.valueOf(t.getTerms()))).toList(),
                aliases.stream().map(Alias::getAlias).toList(),
                contact, tags, originSheetId, arrivedOn, flagReason, flagUntil, approver,
                holds.stream().map(h -> new MergedPerson.Span(h.getFrom(), h.getTo())).toList(),
                pastRetirements.stream().map(r -> new MergedPerson.Span(r.getFrom(), r.getTo())).toList(),
                claimOrders, givenNames);
    }

    /** Give the person (just put back by a merge's undo) the values they had before the merge; their
     *  contact only when {@code withContact}. */
    void restore(MergedPerson m, boolean withContact) {
        setName(m.name());
        grades.clear();
        m.grades().forEach(g -> grades.add(new DatedGrade(g.from(), g.value())));
        terms = m.terms();
        datedTerms.clear();
        m.datedTerms().forEach(t -> datedTerms.add(new DatedTerms(t.from(),
                t.value() == null ? null : Integer.valueOf(t.value()))));
        aliases.clear();
        m.aliases().forEach(a -> aliases.add(new Alias(a)));
        contact = withContact ? m.contact() : null;
        tags = m.tags();
        originSheetId = m.originSheetId();
        arrivedOn = m.arrivedOn();
        flagReason = m.flagReason();
        flagUntil = m.flagUntil();
        approver = m.approver();
        holds.clear();
        m.holds().forEach(h -> holds.add(new Hold(h.from(), h.to())));
        pastRetirements.clear();
        m.pastRetirements().forEach(r -> pastRetirements.add(new PastRetirement(r.from(), r.to())));
    }

    /** Take away one alias going by each of the names (as names are compared), where there is one. */
    void removeAliases(List<String> names) {
        for (String n : names) {
            String key = keyOf(n);
            for (int i = 0; i < aliases.size(); i++) {
                if (aliases.get(i).getAliasKey().equals(key)) {
                    aliases.remove(i);
                    break;
                }
            }
        }
    }
}
