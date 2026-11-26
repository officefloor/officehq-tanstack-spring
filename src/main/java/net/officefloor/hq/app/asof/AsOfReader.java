package net.officefloor.hq.app.asof;

import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Supplier;
import net.officefloor.hq.app.history.HistoryService;
import org.springframework.stereotype.Component;

/**
 * Works something out on the sheet as it stood at the end of a date, as the as-of view does: the
 * work runs against a scratch database holding the sheet as of that date, with the date as its
 * today, through the same services and repositories. Call it outside any transaction, so the work
 * opens its own on the scratch database.
 */
@Component
public class AsOfReader {

    private final HistoryService history;
    private final AsOfTables tables;

    public AsOfReader(HistoryService history, AsOfTables tables) {
        this.history = history;
        this.tables = tables;
    }

    /** What {@code work} answers on the sheet as of {@code date}; none for no such sheet (or no answer). */
    public <T> Optional<T> read(String sheetId, LocalDate date, Supplier<T> work) {
        Optional<String> rows = history.tablesAsOf(sheetId, date);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        try (Scratch scratch = tables.restore(rows.get(), sheetId, date)) {
            AsOfContext.set(scratch.dataSource());
            try {
                return Optional.ofNullable(work.get());
            } finally {
                AsOfContext.clear();
            }
        }
    }
}
