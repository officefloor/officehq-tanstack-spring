package net.officefloor.hq.app.people;

import net.officefloor.hq.app.audit.SheetChange;

/** A grade retired or merged into another on a sheet. */
public record GradeChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static GradeChanged retired(String user, GradeRetired g) {
        return new GradeChanged("GRADE_RETIRED", g.getSheetId(), user, "grade=" + g.getGrade());
    }

    static GradeChanged merged(String sheetId, String user, Grade from, Grade into) {
        return new GradeChanged("GRADE_MERGED", sheetId, user, "from=" + from + " into=" + into);
    }
}
