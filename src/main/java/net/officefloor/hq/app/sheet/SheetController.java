package net.officefloor.hq.app.sheet;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class SheetController {

    public record LoadRequest(
            @NotBlank @Size(max = 200) String id,
            @NotBlank @Size(max = 200) String user) {
    }

    public record TodayRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull LocalDate today) {
    }

    /** A sheet as the screen sees it; {@code today} is ISO yyyy-MM-dd. */
    public record SheetView(String id, LocalDate today, boolean archived, long lastSettleBatch) {
        static SheetView of(Sheet sheet) {
            return new SheetView(sheet.getId(), sheet.getStoredToday(), sheet.isArchived(), sheet.getLastSettleBatch());
        }
    }

    private final SheetService service;
    private final AsOf asOf;
    private final HistoryService history;
    private final SheetCloneService cloner;

    public SheetController(SheetService service, AsOf asOf, HistoryService history, SheetCloneService cloner) {
        this.cloner = cloner;
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet as the screen sees it: as it stood at the end of the screen's as-of date (that
     *  date its today) while one is set, else as it is now. */
    private SheetView view(Sheet sheet) {
        return asOf.date().map(day -> {
            Sheet then = history.sheetOrStartAsOf(sheet.getId(), day);
            return new SheetView(sheet.getId(), day, then.isArchived(), then.getLastSettleBatch());
        }).orElseGet(() -> SheetView.of(sheet));
    }

    /** Load (or start) the sheet with the given id. */
    @PostMapping("/load")
    public SheetView load(@Valid @RequestBody LoadRequest request) {
        return view(service.load(request.id().trim(), request.user().trim()));
    }

    /** Read the sheet as the store holds it now. */
    @GetMapping("/{id}")
    public SheetView get(@PathVariable String id, @RequestParam String user) {
        return view(service.load(id.trim(), user.trim()));
    }

    /** The sheet's id and its descendants' ids (the sheets below it by their parent), the sheet
     *  first. The parent link is not dated: the tree is as it is linked now. */
    @GetMapping("/{id}/consolidation")
    public java.util.List<String> consolidation(@PathVariable String id) {
        return service.withDescendants(id.trim());
    }

    /** The people of the sheet's whole tree as a CSV file (see {@link SheetService#treeCsv}). */
    @GetMapping(value = "/{id}/tree-export", produces = "text/csv")
    public String treeExport(@PathVariable String id) {
        return service.treeCsv(id.trim());
    }

    /** The consolidated figures over the sheet and its descendants: as they stand now, or, while
     *  the screen has an as-of date, each sheet of the tree as it stood at the end of that date (the
     *  date standing in for its today). The tree itself is as it is linked now. */
    @GetMapping("/{id}/consolidated")
    public SheetService.Consolidated consolidated(@PathVariable String id) {
        return service.consolidated(id.trim(), asOf.date().orElse(null));
    }

    /** The steward's dashboard counts over the sheet's descendants (the sheet itself left out):
     *  now, or, while the screen has an as-of date, each as it stood at the end of that date. */
    @GetMapping("/{id}/dashboard")
    public SheetService.DescendantCounts dashboard(@PathVariable String id) {
        return service.descendantCounts(id.trim(), asOf.date().orElse(null));
    }

    /** This sheet compared with another: one line per grade, {@code <grade> <this sheet's
     *  due-total> <the other's>}; no lines when the other sheet does not exist. While the screen has
     *  an as-of date both are taken as of it. */
    @GetMapping("/{id}/compare")
    public java.util.List<String> compare(@PathVariable String id, @RequestParam String other) {
        return service.compare(id.trim(), other.trim(), asOf.date().orElse(null), service.grades(id.trim()));
    }

    /** The people on the sheet and the other sheets of its tree whose name or an alias contains
     *  the text (case ignored): the sheet's own first in list order, then the others' by sheet id. */
    @GetMapping("/{id}/search")
    public java.util.List<SheetService.Found> search(@PathVariable String id,
            @RequestParam(defaultValue = "") String text) {
        return service.search(id.trim(), text);
    }

    public record ArchiveRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** Archive the sheet (a steward only). */
    @PostMapping("/{id}/archive")
    public SheetView archive(@PathVariable String id, @Valid @RequestBody ArchiveRequest request) {
        return SheetView.of(service.archive(id.trim(), request.user().trim()));
    }

    public record CloneRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) String toSheet) {
    }

    /** Clone the sheet to another, never-used id (a steward only); returns the clone. */
    @PostMapping("/{id}/clone")
    public SheetView cloneSheet(@PathVariable String id, @Valid @RequestBody CloneRequest request) {
        return SheetView.of(cloner.cloneSheet(id.trim(), request.user().trim(), request.toSheet().trim()));
    }

    /** Change the sheet's today. */
    @PostMapping("/{id}/today")
    public SheetView setToday(@PathVariable String id, @Valid @RequestBody TodayRequest request) {
        return SheetView.of(service.setToday(id.trim(), request.user().trim(), request.today()));
    }
}
