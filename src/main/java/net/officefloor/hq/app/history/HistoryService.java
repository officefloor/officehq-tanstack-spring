package net.officefloor.hq.app.history;

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetSetting;
import net.officefloor.hq.app.sheet.SheetSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The sheet's past: each time its today changes, the state its figures are worked from (the sheet,
 * its dated settings, rates, people and claims) is recorded as it stands, before the new today takes
 * effect. The state at the end of a date is then the one recorded when the sheet's today last moved
 * from on or before that date to after it — every change made while today was on or before the date
 * is in it, no later one is — or the live state while today has not passed the date.
 */
@Service
public class HistoryService {

    /** The sheet's state at one moment: the entities as they stood, detached from the store. */
    public record State(Sheet sheet, List<SheetSetting> settings, List<Rate> rates, List<Person> people,
            List<Claim> claims) {
    }

    /** Entities are written and read by their fields, as the store holds them. */
    private static final JsonMapper JSON = JsonMapper.builder()
            .changeDefaultVisibility(v -> v.withVisibility(PropertyAccessor.ALL, Visibility.NONE)
                    .withVisibility(PropertyAccessor.FIELD, Visibility.ANY))
            .build();

    private final SheetHistoryRepository history;
    private final SheetSettingRepository settings;
    private final RateRepository rates;
    private final PersonRepository people;
    private final ClaimRepository claims;
    private final SheetTables tables;

    public HistoryService(SheetTables tables, SheetHistoryRepository history, SheetSettingRepository settings, RateRepository rates,
            PersonRepository people, ClaimRepository claims) {
        this.tables = tables;
        this.history = history;
        this.settings = settings;
        this.rates = rates;
        this.people = people;
        this.claims = claims;
    }

    /** Record the sheet as it stands now, its today about to move from {@code before} to {@code after}. */
    @Transactional
    public void record(Sheet sheet, LocalDate before, LocalDate after) {
        String id = sheet.getId();
        State state = new State(sheet, settings.findBySheetIdOrderByKeyAscFromAsc(id),
                rates.findBySheetIdOrderByGradeAscFromDateAsc(id), people.findBySheetIdOrderByPositionAscIdAsc(id),
                claims.findBySheetIdOrderByIdDesc(id));
        history.saveAndFlush(new SheetHistory(id, before, after, JSON.writeValueAsString(state),
                tables.dump(id)));
    }

    /**
     * The sheet's state at the end of a date before its today: the one recorded when today last moved
     * from on or before the date to after it; none when today was never on or before it (nothing on the
     * sheet was made by then).
     */
    @Transactional(readOnly = true)
    public Optional<State> asOf(String sheetId, LocalDate date) {
        return history.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(h -> !h.getTodayBefore().isAfter(date) && h.getTodayAfter().isAfter(date))
                .findFirst()
                .map(h -> JSON.readValue(h.getState(), State.class));
    }

    /**
     * The sheet at the end of a date before its today (see {@link #asOf}): its state and every stored
     * row (see {@link SheetTables}; null for records made before rows were kept); none when today was
     * never on or before it.
     */
    public record Past(State state, String tables) {
    }

    /** The sheet at the end of a date before its today (see {@link Past}); none when today was never on or before it. */
    @Transactional(readOnly = true)
    public Optional<Past> pastAsOf(String sheetId, LocalDate date) {
        return history.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(h -> !h.getTodayBefore().isAfter(date) && h.getTodayAfter().isAfter(date))
                .findFirst()
                .map(h -> new Past(JSON.readValue(h.getState(), State.class), h.getTables()));
    }

    /**
     * Every stored row of the sheet at the end of a date before its today (see {@link #asOf}), as JSON
     * (see {@link SheetTables}): empty when today was never on or before it.
     */
    @Transactional(readOnly = true)
    public Optional<String> tablesAsOf(String sheetId, LocalDate date) {
        return history.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(h -> !h.getTodayBefore().isAfter(date) && h.getTodayAfter().isAfter(date))
                .findFirst()
                .map(SheetHistory::getTables);
    }
}
