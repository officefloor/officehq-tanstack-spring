package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the sheet's state as it stood at the end of each of its todays: each change of today first
 * records the state the changes made under the old today left. The state as of a date is then the
 * one left at the end of the last today on or before it (the current state for the sheet's today or
 * later): the changes made while the sheet's today was on or before that date, and none made later.
 */
@Service
public class HistoryService {

    private final SheetHistoryRepository history;
    private final SheetRepository sheets;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final RateRepository rates;
    private final JsonMapper json = JsonMapper.builder().build();

    public HistoryService(SheetHistoryRepository history, SheetRepository sheets, PersonRepository people,
                          ClaimRepository claims, RateRepository rates) {
        this.history = history;
        this.sheets = sheets;
        this.people = people;
        this.claims = claims;
        this.rates = rates;
    }

    /** Records the state as it stands now, as the end of the sheet's current today. Call it before today changes. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordEndOfToday(String sheetId) {
        Sheet sheet = sheets.findById(sheetId).orElseThrow(() -> new SheetNotFoundException(sheetId));
        history.save(new SheetHistory(sheetId, sheet.getToday(), json.writeValueAsString(current(sheetId))));
    }

    /** The state as it stood at the end of {@code date}. */
    @Transactional(readOnly = true)
    public SheetState asOf(String sheetId, LocalDate date) {
        Sheet sheet = sheets.findById(sheetId).orElseThrow(() -> new SheetNotFoundException(sheetId));
        if (sheet.getToday() == null || !date.isBefore(sheet.getToday())) {
            return current(sheetId);
        }
        return history.findFirstBySheetIdAndTodayLessThanEqualOrderByIdDesc(sheetId, date)
                .map(h -> json.readValue(h.getState(), SheetState.class))
                .orElse(SheetState.EMPTY);
    }

    /** The state as it stands now. */
    private SheetState current(String sheetId) {
        people.flush();
        Sheet sheet = sheets.findById(sheetId).orElseThrow(() -> new SheetNotFoundException(sheetId));
        List<SheetState.SettingRec> settings = sheet.getSettingValues().stream()
                .map(v -> new SheetState.SettingRec(v.getKey(), v.getFrom(), v.getValue())).toList();
        List<SheetState.RateRec> rateRecs = rates.listBySheet(sheetId).stream()
                .map(r -> new SheetState.RateRec(r.getGrade(), r.getFrom(), r.getTo(), r.getPct())).toList();
        List<SheetState.PersonRec> personRecs = people.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(p -> new SheetState.PersonRec(p.getId(), p.getName(), p.getFirstGrade(), p.getGradesFrom(),
                        p.getTerms(), p.getRetiredFrom(),
                        p.getHolds().stream().map(h -> new SheetState.HoldRec(h.getFrom(), h.getTo())).toList()))
                .toList();
        List<SheetState.ClaimRec> claimRecs = claims.findBySheetIdOrderByListedDescIdDesc(sheetId).stream()
                .map(c -> new SheetState.ClaimRec(c.getId(), c.getPersonId(), c.getAmount(), c.getDate(),
                        c.getStatus(), c.getNumber(), c.getSettledDue(), c.isStated(), c.getStatedDue(),
                        c.getCorrects(), c.getDueBy(), c.getDeferredUntil()))
                .toList();
        return new SheetState(sheet.getPolicyDate(), settings, rateRecs, personRecs, claimRecs);
    }
}
