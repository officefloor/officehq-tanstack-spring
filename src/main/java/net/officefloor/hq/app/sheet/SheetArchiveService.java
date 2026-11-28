package net.officefloor.hq.app.sheet;

import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Archiving a sheet: a steward may archive it, once. An archived sheet is shown in full and every change to it is
 *  refused (see {@link ArchiveGuard}). */
@Service
public class SheetArchiveService {

    private final SheetRepository sheets;
    private final SheetService sheetService;
    private final SettingService settings;
    private final ApplicationEventPublisher events;

    public SheetArchiveService(SheetRepository sheets, SheetService sheetService, SettingService settings,
                               ApplicationEventPublisher events) {
        this.sheets = sheets;
        this.sheetService = sheetService;
        this.settings = settings;
        this.events = events;
    }

    @Transactional
    public Sheet archive(String id, String user) {
        Sheet sheet = sheetService.load(id, user);
        sheets.lockById(id);
        if (settings.roleOf(id, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward may archive the sheet");
        }
        sheet = sheets.findById(id).orElseThrow();
        if (sheet.isArchived()) throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet is archived");
        sheet.archive();
        Sheet saved = sheets.saveAndFlush(sheet);
        events.publishEvent(new SheetArchived(id, user));
        return saved;
    }

    /** Whether the sheet is archived (a sheet never loaded is not). */
    @Transactional(readOnly = true)
    public boolean isArchived(String id) {
        return sheets.findById(id).map(Sheet::isArchived).orElse(false);
    }
}
