package net.officefloor.hq.app.people;

import net.officefloor.hq.app.audit.SheetChange;

/** A person added to, or edited on, a sheet. */
public record PersonChanged(String event, String sheetId, String user, String name, Grade grade) implements SheetChange {

    static PersonChanged added(String user, Person p) {
        return new PersonChanged("PERSON_ADDED", p.getSheetId(), user, p.getName(), p.getGrade());
    }

    static PersonChanged edited(String user, Person p) {
        return new PersonChanged("PERSON_EDITED", p.getSheetId(), user, p.getName(), p.getGrade());
    }

    @Override
    public String fields() {
        return "name=" + name + " grade=" + grade.name();
    }
}
