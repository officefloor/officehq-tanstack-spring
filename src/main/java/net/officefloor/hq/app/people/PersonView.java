package net.officefloor.hq.app.people;

import java.time.LocalDate;
import java.util.List;

/**
 * A person as the screen sees it: the grade in force on the sheet's today, their own terms in days
 * in force on the sheet's today (null: none), their own terms from the beginning of time (null: none), the version an editor
 * sends back when it saves, the date they are retired from (null while not retired), whether that date is reached on the
 * sheet's today (their unbound OPEN and PENDING claims then count in no live total), whether they
 * have any hold, their holds, the names of their patrons (sorted), every grade recorded with its from-date,
 * whether the signed-in user watches them, their contact (null: none), their aliases (sorted as names are compared),
 * their patrons with each one's share of 100.00 (sorted by name), and whether they clash: their name
 * or an alias is used as a name or alias on another sheet of the sheet's tree, the sheet they came
 * from by a transfer (null for anyone not transferred), their past retirements by from-date, and
 * whether they are the signed-in user: the person on the sheet with the user's name or alias,
 * compared as names are, and their tags, sorted (empty when none), and the SNAPSHOTs written for
 * them, oldest first, and the reason they are flagged while the flag is in force on the sheet's
 * today (null otherwise), and their approver: the user who may approve or reject their PENDING claims
 * as a steward may (null: none).
 */
public record PersonView(long id, String name, String grade, Integer terms, Integer ownTerms, long version, boolean retired,
        String retiredFrom, boolean retirementReached, boolean held, List<HoldView> holds, List<String> patrons, List<GradeView> grades,
        boolean watched, String contact, List<String> aliases, List<PatronShareView> patronShares, boolean clashing, String origin,
        List<RetirementView> pastRetirements, boolean me, List<String> tags,
        List<SnapshotView> snapshots, String flag, String approver) {

    /** A SNAPSHOT written for the person: the day being left and their due-total on it. */
    public record SnapshotView(String day, String dueTotal) {
    }

    /** A patron by name with their share (two decimals) of the person's 100.00, and their grade in force on the sheet's today. */
    public record PatronShareView(String name, String share, String grade) {
    }

    /** A hold on the person, from {@code from} to {@code to} (null: open ended), both inclusive. */
    public record HoldView(String from, String to) {
    }

    /** A past retirement of the person, from {@code from} to the day they were unretired. */
    public record RetirementView(String from, String to) {
    }

    /** A grade recorded for the person, applying from {@code from} (null: the beginning of time). */
    public record GradeView(String from, String grade) {
    }

    static PersonView of(Person person, LocalDate today, List<String> patrons, boolean watched, List<String> aliases,
            List<PatronShareView> patronShares, boolean clashing, boolean me) {
        return new PersonView(person.getId(), person.getName(), person.gradeOn(today), person.termsOn(today), person.getTerms(), person.getVersion(),
                person.isRetired(), person.getRetiredFrom() == null ? null : person.getRetiredFrom().toString(),
                person.isRetirementReachedOn(today),
                person.isHeld(),
                person.getHolds().stream()
                        .map(h -> new HoldView(h.getFrom().toString(), h.getTo() == null ? null : h.getTo().toString()))
                        .toList(),
                patrons,
                person.getGrades().stream()
                        .map(g -> new GradeView(g.getFrom() == null ? null : g.getFrom().toString(), g.getGrade()))
                        .toList(),
                watched, person.getContact(), aliases, patronShares, clashing, person.getOriginSheetId(),
                person.getPastRetirements().stream()
                        .map(r -> new RetirementView(r.getFrom().toString(), r.getTo().toString()))
                        .toList(),
                me, person.getTags(),
                person.getSnapshots().stream()
                        .map(s -> new SnapshotView(s.getDay().toString(), s.getDueTotal()))
                        .toList(),
                person.flagReasonOn(today), person.getApprover());
    }
}
