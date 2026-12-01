package net.officefloor.hq.app.sheet;

/** A sheet as the screen sees it: its id and its today (yyyy-MM-dd). */
public record SheetView(String id, String today) {

    static SheetView of(Sheet sheet) {
        return new SheetView(sheet.getId(), sheet.getToday().toString());
    }
}
