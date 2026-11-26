package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.Optional;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The sheet as it stood at the end of past days. Each time the sheet's today moves off a day, the
 * sheet's figures are kept as they stand; the sheet as of a past date is the one kept at the end of the
 * latest day on or before it — every change made while the sheet's today was on or before the date.
 */
@Service
public class SheetHistoryService {

    private final SheetSnapshotRepository snapshots;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final JsonMapper json;

    public SheetHistoryService(SheetSnapshotRepository snapshots, PersonRepository people, ClaimRepository claims,
            RateRepository rates, JsonMapper json) {
        this.snapshots = snapshots;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
        this.json = json;
    }

    /**
     * Keep the sheet as it stands now as the end of its today. Called, in the caller's transaction,
     * just before the sheet's today moves to another day.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void endOfDay(Sheet sheet) {
        SheetState state = SheetState.of(sheet, rates.findBySheetIdOrderByGradeAscFromDateAsc(sheet.getId()),
                people.findBySheetIdOrderByIdAsc(sheet.getId()), claims.findBySheetIdOrderByIdDesc(sheet.getId()));
        snapshots.save(new SheetSnapshot(sheet.getId(), sheet.getToday(), json.writeValueAsString(state)));
    }

    /**
     * The sheet as it stood at the end of the date (before the sheet's today), its today that date;
     * empty when the sheet's today never was on or before it (nothing had been made on it yet).
     */
    @Transactional(readOnly = true)
    public Optional<SheetState.View> asOf(String sheetId, LocalDate day) {
        return snapshots.findFirstBySheetIdAndLastDayLessThanEqualOrderByIdDesc(sheetId, day)
                .map(s -> json.readValue(s.getState(), SheetState.class).view(day));
    }
}
