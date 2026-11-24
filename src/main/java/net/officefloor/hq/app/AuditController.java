package net.officefloor.hq.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The audit viewer: the sheet's audit lines as the audit file holds them, newest first. Filtered by
 *  the name of a person transferred here, the lines about them on the sheet they came from follow,
 *  newest first. Filtered by a name, the matching lines of the sheet's descendants follow this
 *  sheet's own (each sheet's newest first, sheets by id), before those from the sheet a person came
 *  from. It reads the file; it keeps no record of its own. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/audit")
public class AuditController {

    private final Audit audit;
    private final PersonRepository people;
    private final SheetService sheets;

    public AuditController(Audit audit, PersonRepository people, SheetService sheets) {
        this.audit = audit;
        this.people = people;
        this.sheets = sheets;
    }

    @GetMapping
    public List<String> lines(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestParam(name = "name", required = false, defaultValue = "") @Size(max = 200) String name) {
        List<String> sheetLines = audit.linesFor(sheetId, name);
        String wanted = name.strip();
        if (wanted.isEmpty()) {
            return sheetLines;
        }
        // The matching lines of the sheet's descendants, sheets by id.
        List<String> lines = new ArrayList<>(sheetLines);
        sheets.descendants(sheetId).stream().map(Sheet::getId).sorted()
                .forEach(id -> lines.addAll(audit.linesFor(id, wanted)));
        // A person transferred here: after this sheet's lines, those about them on the sheet they came from.
        return people.findFirstBySheetIdAndNameIgnoreCase(sheetId, wanted)
                .filter(p -> p.getTransferredFrom() != null)
                .map(p -> {
                    List<String> all = new ArrayList<>(lines);
                    all.addAll(audit.linesBeforeTransfer(p.getTransferredFrom(), sheetId, p.getName()));
                    return (List<String>) all;
                })
                .orElse(lines);
    }
}
