package net.officefloor.hq.app.crews;

import net.officefloor.hq.app.audit.SheetChange;

/** A crew added to a sheet, or a member added to a crew. */
public record CrewChanged(String event, String sheetId, String user, String fields) implements SheetChange {

    static CrewChanged added(String user, Crew c, String lead) {
        return new CrewChanged("CREW_ADDED", c.getSheetId(), user, "name=" + c.getName() + " lead=" + lead);
    }

    static CrewChanged memberAdded(String user, Crew c, String person) {
        return new CrewChanged("CREW_MEMBER_ADDED", c.getSheetId(), user, "crew=" + c.getName() + " name=" + person);
    }
}
