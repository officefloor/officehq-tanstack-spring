package net.officefloor.hq.app.rollup;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class SnapshotLineController {

    private final SnapshotLineRepository lines;

    public SnapshotLineController(SnapshotLineRepository lines) {
        this.lines = lines;
    }

    /** Each person's snapshot lines ({@code <the day being left> <due-total>}), oldest first, by person id. */
    @GetMapping("/snapshot-lines")
    @Transactional(readOnly = true)
    public Map<Long, List<String>> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        Map<Long, List<String>> out = new LinkedHashMap<>();
        for (SnapshotLine l : lines.findBySheetIdOrderByIdAsc(sheet)) {
            out.computeIfAbsent(l.getPersonId(), k -> new ArrayList<>()).add(l.shown());
        }
        return out;
    }
}
