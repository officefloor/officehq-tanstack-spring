package net.officefloor.hq.app.audit;

import java.util.List;
import net.officefloor.hq.app.Audit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The audit viewer: reads the sheet's lines from the audit file (it keeps no record of its own). */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class AuditController {

    private final Audit audit;

    public AuditController(Audit audit) {
        this.audit = audit;
    }

    /** The sheet's audit lines, newest first; with {@code name}, only those about that person. */
    @GetMapping("/audit")
    public List<String> lines(@PathVariable String sheetId,
            @RequestParam(name = "name", required = false, defaultValue = "") String name) {
        return audit.lines(sheetId.trim(), name);
    }
}
