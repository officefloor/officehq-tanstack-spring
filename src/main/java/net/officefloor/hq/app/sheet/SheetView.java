package net.officefloor.hq.app.sheet;

/** A sheet as the screen sees it: its id and its today (yyyy-MM-dd) and whether it is archived;
 *  lastSettleBatch the number of its last bulk settle batch, null when none. */
public record SheetView(String id, String today, boolean archived, Long lastSettleBatch) {

    static SheetView of(Sheet sheet) {
        return new SheetView(sheet.getId(), sheet.getToday().toString(), sheet.isArchived(),
                sheet.getLastSettleBatch() == 0 ? null : sheet.getLastSettleBatch());
    }
}
