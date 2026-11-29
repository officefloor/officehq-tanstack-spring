package net.officefloor.hq.app.rollup;

import net.officefloor.hq.app.audit.SheetChange;

/** A person's score as it stood on the day the sheet's today is leaving, while the score log is on:
 *  SCORE name=… score=… */
record ScoreLogged(String sheetId, String user, String name, long score) implements SheetChange {

    @Override
    public String event() {
        return "SCORE";
    }

    @Override
    public String fields() {
        return "name=" + name + " score=" + score;
    }

    /** Written, like the SNAPSHOT lines, while the today being left is still the sheet's today. */
    @Override
    public boolean reportsFigures() {
        return false;
    }
}
