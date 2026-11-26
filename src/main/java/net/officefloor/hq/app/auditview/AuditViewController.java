package net.officefloor.hq.app.auditview;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/audit")
public class AuditViewController {

    private final AuditViewService service;

    public AuditViewController(AuditViewService service) {
        this.service = service;
    }

    /** The sheet's audit lines as the file holds them, newest first; optionally only those about a person. */
    @GetMapping
    public List<String> lines(@PathVariable String sheetId, @RequestParam(defaultValue = "") String filter) {
        return service.lines(sheetId, filter);
    }
}
