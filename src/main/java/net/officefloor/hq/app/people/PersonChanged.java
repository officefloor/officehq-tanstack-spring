package net.officefloor.hq.app.people;

import net.officefloor.hq.app.audit.SheetChange;

/** A person added to, edited on, retired from, held on, or given a patron on a sheet. */
public record PersonChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    /** {@code grade}: the grade in force on the sheet's today. */
    static PersonChanged added(String user, Person p, Grade grade) {
        return new PersonChanged("PERSON_ADDED", p.getSheetId(), user,
                nameAndGrade(p, grade) + (p.getTerms() == null ? "" : " terms=" + p.getTerms())
                        + (p.getContact() == null ? "" : " contact=" + p.getContact()));
    }

    /** {@code grade}: the grade in force on the sheet's today after the save; {@code termsChanged}: the save changed
     *  the person's own terms ({@code terms}: those in force on the sheet's today, shown, empty when none); {@code contactChanged}: the save changed the person's
     *  contact (shown, empty when cleared). */
    static PersonChanged edited(String user, Person p, Grade grade, Integer terms, boolean termsChanged,
                                boolean contactChanged) {
        return new PersonChanged("PERSON_EDITED", p.getSheetId(), user, nameAndGrade(p, grade)
                + (termsChanged ? " terms=" + (terms == null ? "" : terms) : "")
                + (contactChanged ? " contact=" + (p.getContact() == null ? "" : p.getContact()) : ""));
    }

    /** {@code position}: the person's new place in the list, counting from 1. */
    static PersonChanged moved(String user, Person p, int position) {
        return new PersonChanged("PERSON_MOVED", p.getSheetId(), user, "name=" + p.getName() + " position=" + position);
    }

    static PersonChanged retired(String user, Person p) {
        return new PersonChanged("PERSON_RETIRED", p.getSheetId(), user,
                "name=" + p.getName() + " from=" + p.getRetiredFrom());
    }

    static PersonChanged unretired(String user, Person p, java.time.LocalDate on) {
        return new PersonChanged("PERSON_UNRETIRED", p.getSheetId(), user, "name=" + p.getName() + " on=" + on);
    }

    static PersonChanged held(String user, Person p, java.time.LocalDate from) {
        return new PersonChanged("PERSON_HELD", p.getSheetId(), user, "name=" + p.getName() + " from=" + from);
    }

    static PersonChanged flagged(String user, Person p, String reason, java.time.LocalDate until) {
        return new PersonChanged("PERSON_FLAGGED", p.getSheetId(), user,
                "name=" + p.getName() + " reason=" + reason + " until=" + until);
    }

    static PersonChanged approverSet(String user, Person p) {
        return new PersonChanged("APPROVER_SET", p.getSheetId(), user,
                "name=" + p.getName() + " user=" + (p.getApprover() == null ? "" : p.getApprover()));
    }

    static PersonChanged patronAdded(String user, Person p, Person patron) {
        return new PersonChanged("PATRON_ADDED", p.getSheetId(), user, "name=" + p.getName() + " patron=" + patron.getName());
    }

    static PersonChanged aliasAdded(String user, Person p, String alias) {
        return new PersonChanged("PERSON_ALIAS_ADDED", p.getSheetId(), user, "name=" + p.getName() + " alias=" + alias);
    }

    static PersonChanged merged(String user, Person from, Person into) {
        return merged(user, from.getName(), into);
    }

    static PersonChanged merged(String user, String from, Person into) {
        return new PersonChanged("PERSON_MERGED", into.getSheetId(), user, "from=" + from + " into=" + into.getName());
    }

    /** {@code from}: the person they had been merged into. */
    static PersonChanged mergeUndone(String user, Person p, Person from) {
        return new PersonChanged("PERSON_MERGE_UNDONE", p.getSheetId(), user,
                "name=" + p.getName() + " from=" + from.getName());
    }

    /** Written on the sheet the person left. */
    static PersonChanged transferredOut(String user, String sheetId, Person p, String to) {
        return new PersonChanged("PERSON_TRANSFERRED", sheetId, user, "name=" + p.getName() + " to=" + to);
    }

    /** Written on the sheet the person arrived on. */
    static PersonChanged transferredIn(String user, Person p, String from) {
        return new PersonChanged("PERSON_TRANSFERRED", p.getSheetId(), user, "name=" + p.getName() + " from=" + from);
    }

    /** Written on the sheet {@code sheetId} the person arrived on, as they merged there into another. */
    static PersonChanged arrived(String user, String sheetId, String name, String from) {
        return new PersonChanged("PERSON_TRANSFERRED", sheetId, user, "name=" + name + " from=" + from);
    }

    /** Written on the sheet the person was transferred back from, as their transfer there is undone. */
    static PersonChanged transferUndone(String user, String sheetId, String name, String to) {
        return new PersonChanged("PERSON_TRANSFER_UNDONE", sheetId, user, "name=" + name + " to=" + to);
    }

    static PersonChanged watched(String user, Person p) {
        return new PersonChanged("PERSON_WATCHED", p.getSheetId(), user, "name=" + p.getName());
    }

    static PersonChanged unwatched(String user, Person p) {
        return new PersonChanged("PERSON_UNWATCHED", p.getSheetId(), user, "name=" + p.getName());
    }

    private static String nameAndGrade(Person p, Grade grade) {
        return "name=" + p.getName() + " grade=" + grade.name();
    }
}
