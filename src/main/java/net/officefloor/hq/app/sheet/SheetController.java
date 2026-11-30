package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import net.officefloor.hq.app.history.AsOfFilter;
import net.officefloor.hq.app.history.SheetAsOf;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record LoadRequest(@NotBlank @Size(max = 200) String user) {
    }

    public record TodayRequest(@NotBlank @Size(max = 200) String user, @NotNull LocalDate today) {
    }

    public record ArchiveRequest(@NotBlank @Size(max = 200) String user) {
    }

    public record CloneRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 200) String to) {
    }

    /** The id of the clone just made. */
    public record CloneView(String to) {
    }

    /** `lastBatch` the number of the sheet's last bulk-settle batch, null when there has been none. */
    public record SheetView(String id, LocalDate today, boolean archived, Integer lastBatch) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getToday(), sheet.isArchived(),
                    sheet.getLastSettleBatch() == 0 ? null : sheet.getLastSettleBatch());
        }
    }

    private final SheetService service;
    private final SheetAsOf sheetAsOf;
    private final SheetCloneService cloner;

    public SheetController(SheetService service, SheetAsOf sheetAsOf, SheetCloneService cloner) {
        this.cloner = cloner;
        this.service = service;
        this.sheetAsOf = sheetAsOf;
    }

    /** Load (and, the first time, start) the sheet with this id; given an as-of date (the screen's
     *  as-of view), the sheet as it stood at the end of that date, with that date as its today. */
    @PostMapping("/{id}/load")
    public SheetView load(@PathVariable String id, @Valid @RequestBody LoadRequest request,
            @RequestHeader(name = AsOfFilter.HEADER, required = false) String asOfHeader) {
        String sheetId = id.trim();
        SheetView now = SheetView.of(service.load(sheetId, request.user().trim()));
        LocalDate asOf = AsOfFilter.asOf(asOfHeader);
        if (asOf == null) {
            return now;
        }
        synchronized (SheetAsOf.lockFor(sheetId)) {
            return sheetAsOf.atEndOf(sheetId, asOf, then -> SheetView.of(service.find(sheetId)));
        }
    }

    /** Change the sheet's today. */
    @PostMapping("/{id}/today")
    public SheetView setToday(@PathVariable String id, @Valid @RequestBody TodayRequest request) {
        return SheetView.of(service.setToday(id.trim(), request.user().trim(), request.today()));
    }

    /** Archive the sheet (a steward only): every change to it is refused from then on. */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable String id, @Valid @RequestBody ArchiveRequest request) {
        return SheetView.of(service.archive(id.trim(), request.user().trim()));
    }

    /** Clone the sheet to another, never used, id (a steward only). */
    @PostMapping("/{id}/clone")
    public CloneView cloneSheet(@PathVariable String id, @Valid @RequestBody CloneRequest request) {
        return new CloneView(cloner.cloneSheet(id.trim(), request.user().trim(), request.to()));
    }
}
