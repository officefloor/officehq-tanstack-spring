package net.officefloor.hq.app.sheet;

import java.time.LocalDate;

/**
 * Told when a sheet's today has changed, inside the change's transaction with the sheet locked,
 * after the new today is saved and before the figures that move with it are recorded; {@code left}
 * is the day being left — the user acts in the role they had on it.
 */
public interface TodayListener {

    void todayChanged(String sheetId, String user, LocalDate today, LocalDate left);
}
