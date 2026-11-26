package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The snapshot lines written for the sheet's people. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/snapshot-lines")
public class SnapshotLineController {

    /** One snapshot line: the person, the day being left, their due-total then. */
    public record SnapshotLineView(long personId, LocalDate day, String dueTotal) {
    }

    private final SnapshotLineRepository lines;

    public SnapshotLineController(SnapshotLineRepository lines) {
        this.lines = lines;
    }

    /** Every snapshot line of the sheet, oldest first. */
    @GetMapping
    @Transactional(readOnly = true)
    public List<SnapshotLineView> list(@PathVariable String sheetId) {
        return lines.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(l -> new SnapshotLineView(l.getPersonId(), l.getDay(), l.getDueTotal()))
                .toList();
    }
}
