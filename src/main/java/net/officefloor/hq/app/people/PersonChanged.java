package net.officefloor.hq.app.people;

import net.officefloor.hq.app.audit.SheetChange;

/** A person added to, edited on, retired from, held on, or given a patron on a sheet. */
public record PersonChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    /** {@code grade}: the grade in force on the sheet's today. */
    static PersonChanged added(String user, Person p, Grade grade) {
        return new PersonChanged("PERSON_ADDED", p.getSheetId(), user, nameAndGrade(p, grade));
    }

    /** {@code grade}: the grade in force on the sheet's today after the save. */
    static PersonChanged edited(String user, Person p, Grade grade) {
        return new PersonChanged("PERSON_EDITED", p.getSheetId(), user, nameAndGrade(p, grade));
    }

    static PersonChanged retired(String user, Person p) {
        return new PersonChanged("PERSON_RETIRED", p.getSheetId(), user,
                "name=" + p.getName() + " from=" + p.getRetiredFrom());
    }

    static PersonChanged held(String user, Person p, java.time.LocalDate from) {
        return new PersonChanged("PERSON_HELD", p.getSheetId(), user, "name=" + p.getName() + " from=" + from);
    }

    static PersonChanged patronAdded(String user, Person p, Person patron) {
        return new PersonChanged("PATRON_ADDED", p.getSheetId(), user, "name=" + p.getName() + " patron=" + patron.getName());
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
