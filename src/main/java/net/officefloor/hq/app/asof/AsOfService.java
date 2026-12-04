package net.officefloor.hq.app.asof;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Optional;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sheet as of a date: as it stood at the end of the last day on or before it, counting every
 * change made while the sheet's today was on or before the date and none made later, with the
 * date standing in for the sheet's today.
 *
 * Its history is the sheet's state recorded after every change taken on it ({@link #record}); a
 * view as of a date puts the last state recorded while today was on or before it back on the
 * sheet ({@link #putBack}) inside a transaction that is always rolled back, so the store, the
 * audit file and every other user are unaffected.
 */
@Service
public class AsOfService {

    private final SheetSnapshotRepository snapshots;
    private final SheetRepository sheets;
    private final SheetState state;

    public AsOfService(SheetSnapshotRepository snapshots, SheetRepository sheets, SheetState state) {
        this.snapshots = snapshots;
        this.sheets = sheets;
        this.state = state;
    }

    /** Records the sheet's state now, with its today (unless it is just as last recorded). */
    @Transactional
    public void record(String sheetId) {
        Optional<Sheet> sheet = sheets.findById(sheetId);
        if (sheet.isEmpty()) {
            return;
        }
        LocalDate today = sheet.get().getToday();
        byte[] now = state.capture(sheetId);
        Optional<SheetSnapshot> last = snapshots.findFirstBySheetIdOrderByIdDesc(sheetId);
        if (last.isPresent() && last.get().getToday().equals(today) && Arrays.equals(last.get().getState(), now)) {
            return;
        }
        snapshots.save(new SheetSnapshot(sheetId, today, now));
    }

    /**
     * Puts the sheet as of {@code day} in place of the sheet itself, on the caller's transaction —
     * which must be rolled back. A sheet never loaded is left as it is.
     */
    @Transactional
    public void putBack(String sheetId, LocalDate day) {
        if (sheets.findById(sheetId).isEmpty()) {
            return;
        }
        byte[] then = snapshots.findFirstBySheetIdAndTodayLessThanEqualOrderByIdDesc(sheetId, day)
                .map(SheetSnapshot::getState)
                .orElse(null);
        state.restore(sheetId, then, day);
    }

    /**
     * Puts {@code day} in place of the sheet's today, on the caller's transaction — which must be
     * rolled back — and nothing else: none of what a change of today does happens. A sheet never
     * loaded is left as it is.
     */
    @Transactional
    public void preview(String sheetId, LocalDate day) {
        state.previewToday(sheetId, day);
    }

    /** Whether any state of the sheet was recorded while its today was on or before {@code day}. */
    @Transactional(readOnly = true)
    public boolean hasStateOn(String sheetId, LocalDate day) {
        return snapshots.existsBySheetIdAndTodayLessThanEqual(sheetId, day);
    }
}
