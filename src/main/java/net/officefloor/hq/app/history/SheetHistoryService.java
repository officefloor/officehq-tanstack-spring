package net.officefloor.hq.app.history;

import java.time.LocalDate;
import java.util.Optional;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetParentRepository;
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
    private final SheetTables tables;
    private final SheetParentRepository parents;
    private final net.officefloor.hq.app.rate.RateVersionRepository rateVersions;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public SheetHistoryService(SheetSnapshotRepository snapshots, PersonRepository people, ClaimRepository claims,
            RateRepository rates, JsonMapper json, SheetTables tables, javax.sql.DataSource dataSource,
            SheetParentRepository parents, net.officefloor.hq.app.rate.RateVersionRepository rateVersions) {
        this.rateVersions = rateVersions;
        this.parents = parents;
        this.tables = tables;
        this.jdbc = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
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
        java.util.List<java.util.List<net.officefloor.hq.app.rate.Rate>> ancestorRates = parents
                .ancestors(sheet.getId(), SheetParentRepository.RATE_LEVELS).stream()
                .map(rates::findBySheetIdOrderByGradeAscFromDateAsc).toList();
        SheetState state = SheetState.of(sheet, rates.findBySheetIdOrderByGradeAscFromDateAsc(sheet.getId()),
                people.findBySheetIdOrderByPositionAscIdAsc(sheet.getId()), claims.findBySheetIdOrderByIdDesc(sheet.getId()),
                ancestorRates, r -> rateVersions.findByRateIdOrderByVersionDesc(r.getId()).stream()
                        .map(v -> new SheetState.RateVersionState(v.getPct(), v.getToDate(), v.getForwardAfter()))
                        .toList());
        // Flush first, so every row kept for the sheet is read as it stands.
        people.flush();
        snapshots.save(new SheetSnapshot(sheet.getId(), sheet.getToday(), json.writeValueAsString(state),
                json.writeValueAsString(tables.read(sheet.getId()))));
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

    /**
     * Put the whole sheet in the store, in the caller's transaction (which must be rolled back, never
     * committed), as it stood at the end of the last day on or before the date, its today that date:
     * every change made while the sheet's today was on or before the date, and none made later. While
     * the sheet's today is on or before the date that is the sheet as it stands now. Nothing is done
     * for a sheet that does not exist.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    @SuppressWarnings("unchecked")
    public void showAsOf(String sheetId, LocalDate day) {
        showAsOf(sheetId, day, false);
    }

    /**
     * As {@link #showAsOf(String, LocalDate)}; with {@code keepIfNone}, a sheet with nothing kept on or before
     * the date (its today always after it) is left as it stands rather than emptied. Returns false when the
     * sheet is shown as not yet made on the date (emptied, or left as it stands for want of anything kept),
     * true otherwise (and for a sheet that does not exist).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    @SuppressWarnings("unchecked")
    public boolean showAsOf(String sheetId, LocalDate day, boolean keepIfNone) {
        // Taking the sheet's row first keeps two such views of one sheet from interleaving.
        if (jdbc.update("UPDATE sheet SET today = today WHERE id = ?", sheetId) == 0) {
            return true;
        }
        LocalDate today = jdbc.queryForObject("SELECT today FROM sheet WHERE id = ?", LocalDate.class, sheetId);
        if (today.isAfter(day)) {
            java.util.Map<String, java.util.List<java.util.Map<String, String>>> rows = snapshots
                    .findFirstBySheetIdAndLastDayLessThanEqualOrderByIdDesc(sheetId, day)
                    .map(SheetSnapshot::getTables)
                    .map(t -> (java.util.Map<String, java.util.List<java.util.Map<String, String>>>) json.readValue(t,
                            java.util.Map.class))
                    .orElse(null);
            if (rows == null && keepIfNone) {
                return false;
            }
            tables.write(sheetId, rows);
            if (rows == null) {
                jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", day, sheetId);
                return false;
            }
        }
        jdbc.update("UPDATE sheet SET today = ? WHERE id = ?", day, sheetId);
        return true;
    }
}
