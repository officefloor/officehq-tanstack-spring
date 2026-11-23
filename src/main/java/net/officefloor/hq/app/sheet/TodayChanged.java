package net.officefloor.hq.app.sheet;

import java.time.LocalDate;

/**
 * Published, inside the change's transaction, once a sheet's new today is saved and before the
 * figures moved by it are recorded: features that act on the new today (such as closing periods
 * past their grace days) listen for it.
 */
public record TodayChanged(String sheetId, String user, LocalDate today, Integer graceDays) {
}
