package net.officefloor.hq.app.setting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the sheet's settings: its clerk limit (none: no limit). */
@Service
public class SettingService {

    private final SheetService sheets;
    private final Audit audit;

    public SettingService(SheetService sheets, Audit audit) {
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return sheets.get(sheetId).getClerkLimit();
    }

    /** Sets the clerk limit (null: no limit), at two decimals. */
    @Transactional
    public Sheet setClerkLimit(String sheetId, String user, BigDecimal limit) {
        Sheet sheet = sheets.get(sheetId);
        BigDecimal scaled = limit == null ? null : limit.setScale(2, RoundingMode.UNNECESSARY);
        sheet.setClerkLimit(scaled);
        audit.recordOnCommit("SETTING_CHANGED sheet=" + sheetId + " by=" + user.strip()
                + " key=clerk-limit value=" + (scaled == null ? "" : scaled.toPlainString()));
        return sheet;
    }
}
