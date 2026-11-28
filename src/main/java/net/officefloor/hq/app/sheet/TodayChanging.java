package net.officefloor.hq.app.sheet;

import java.time.LocalDate;

/** The sheet's today is about to move off {@code from} (nothing changed yet): published inside the change, so a
 *  listener may record the sheet as it stood at the end of that day. */
public record TodayChanging(String sheetId, LocalDate from) {}
