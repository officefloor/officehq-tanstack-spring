package net.officefloor.hq.app.history;

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetSetting;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The sheet's change history: a snapshot of each claim, person, rate, setting and the sheet itself
 * after every change made to it, stamped with the sheet's today when the change was made. A sheet
 * "as of" a date is rebuilt from it: every change made while the sheet's today was on or before
 * that date counts, every later change does not.
 */
@Service
public class HistoryService {

    private static final JsonMapper JSON = JsonMapper.builder()
            .changeDefaultVisibility(v -> v
                    .withVisibility(PropertyAccessor.FIELD, Visibility.ANY)
                    .withVisibility(PropertyAccessor.GETTER, Visibility.NONE)
                    .withVisibility(PropertyAccessor.IS_GETTER, Visibility.NONE)
                    .withVisibility(PropertyAccessor.SETTER, Visibility.NONE)
                    .withVisibility(PropertyAccessor.CREATOR, Visibility.NONE))
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final JdbcTemplate jdbc;

    public HistoryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Record a snapshot of an entity just changed (or removed), within the change's transaction. */
    void record(Object entity, boolean removed) {
        String sheetId;
        String id;
        LocalDate madeOn;
        if (entity instanceof Sheet s) {
            sheetId = s.getId();
            id = s.getId();
            madeOn = s.getToday();
        } else {
            if (entity instanceof Claim c) {
                sheetId = c.getSheetId();
                id = String.valueOf(c.getId());
            } else if (entity instanceof Person p) {
                sheetId = p.getSheetId();
                id = String.valueOf(p.getId());
            } else if (entity instanceof Rate r) {
                sheetId = r.getSheetId();
                id = String.valueOf(r.getId());
            } else if (entity instanceof SheetSetting s) {
                sheetId = s.getSheetId();
                id = String.valueOf(s.getId());
            } else {
                return;
            }
            madeOn = jdbc.query("SELECT today FROM sheet WHERE id = ?",
                    rs -> rs.next() ? rs.getObject(1, LocalDate.class) : null, sheetId);
        }
        if (madeOn == null || id == null) {
            return;
        }
        jdbc.update("INSERT INTO history (sheet_id, entity, entity_id, made_on, payload) VALUES (?, ?, ?, ?, ?)",
                sheetId, entity.getClass().getSimpleName(), id, madeOn,
                removed ? null : JSON.writeValueAsString(entity));
    }

    /** Each entity of a type on the sheet as it stood at the end of {@code day}, by id: its last
     *  snapshot made while the sheet's today was on or before the day; an entity not yet made then,
     *  or removed by then, is absent. */
    @Transactional(readOnly = true)
    public <T> Map<String, T> asOf(String sheetId, Class<T> type, LocalDate day) {
        Map<String, String> last = new LinkedHashMap<>();
        jdbc.query("SELECT entity_id, payload FROM history WHERE sheet_id = ? AND entity = ? AND made_on <= ?"
                + " ORDER BY id", rs -> {
                    last.put(rs.getString(1), rs.getString(2));
                }, sheetId, type.getSimpleName(), day);
        Map<String, T> result = new LinkedHashMap<>();
        last.forEach((id, payload) -> {
            if (payload != null) {
                result.put(id, JSON.readValue(payload, type));
            }
        });
        return result;
    }

    /** The sheet as it stood at the end of {@code day}, with its settings as they stood then and the
     *  day standing in for its today; null when the sheet had no state recorded by then. */
    @Transactional(readOnly = true)
    public Sheet sheetAsOf(String sheetId, LocalDate day) {
        Sheet sheet = asOf(sheetId, Sheet.class, day).get(sheetId);
        if (sheet == null) {
            return null;
        }
        sheet.restoreSettings(asOf(sheetId, SheetSetting.class, day).values());
        sheet.setToday(day);
        return sheet;
    }
}
