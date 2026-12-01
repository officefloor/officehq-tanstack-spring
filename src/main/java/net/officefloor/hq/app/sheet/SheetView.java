package net.officefloor.hq.app.sheet;

/** A sheet as the screen sees it. */
public record SheetView(String id) {

    static SheetView of(Sheet sheet) {
        return new SheetView(sheet.getId());
    }
}
