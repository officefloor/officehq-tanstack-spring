package net.officefloor.hq.app.snapshot;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The snapshot lines of a sheet's people. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class SnapshotController {

    /** One snapshot line: the person, the day being left and their due-total then (as shown). */
    public record SnapshotView(long personId, LocalDate day, String dueTotal) {
    }

    private final PersonSnapshotRepository snapshots;

    public SnapshotController(PersonSnapshotRepository snapshots) {
        this.snapshots = snapshots;
    }

    /** Every snapshot line of the sheet, oldest first. */
    @GetMapping("/snapshots")
    @Transactional(readOnly = true)
    public List<SnapshotView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId) {
        return snapshots.findBySheetIdOrderByIdAsc(sheetId).stream()
                .map(s -> new SnapshotView(s.getPersonId(), s.getDay(), s.getDueTotal())).toList();
    }
}
