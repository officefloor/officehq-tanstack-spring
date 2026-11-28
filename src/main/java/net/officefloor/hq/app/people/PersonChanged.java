package net.officefloor.hq.app.people;

import net.officefloor.hq.app.audit.SheetChange;

/** A person added to, edited on, retired from, or held or released on a sheet. */
public record PersonChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static PersonChanged added(String user, Person p) {
        return new PersonChanged("PERSON_ADDED", p.getSheetId(), user, nameAndGrade(p));
    }

    static PersonChanged edited(String user, Person p) {
        return new PersonChanged("PERSON_EDITED", p.getSheetId(), user, nameAndGrade(p));
    }

    static PersonChanged retired(String user, Person p) {
        return new PersonChanged("PERSON_RETIRED", p.getSheetId(), user,
                "name=" + p.getName() + " from=" + p.getRetiredFrom());
    }

    static PersonChanged held(String user, Person p) {
        return new PersonChanged(p.isHeld() ? "PERSON_HELD" : "PERSON_RELEASED", p.getSheetId(), user, "name=" + p.getName());
    }

    private static String nameAndGrade(Person p) {
        return "name=" + p.getName() + " grade=" + p.getGrade().name();
    }
}
