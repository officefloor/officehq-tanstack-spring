package net.officefloor.hq.app.sheet;

import java.time.LocalDate;

/**
 * Told when a sheet's today has changed, inside the change's transaction with the sheet locked,
 * after the new today is saved and before the figures that move with it are recorded.
 */
public interface TodayListener {

    void todayChanged(String sheetId, String user, LocalDate today);
}
