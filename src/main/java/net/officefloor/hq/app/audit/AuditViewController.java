package net.officefloor.hq.app.audit;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class AuditViewController {

    private final AuditViewService service;

    public AuditViewController(AuditViewService service) {
        this.service = service;
    }

    /** The sheet's audit lines as the file holds them, newest first; with a name, only those about that person. */
    @GetMapping("/audit")
    public List<String> lines(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestParam(defaultValue = "") @Size(max = 200) String name) {
        return service.lines(sheet.trim(), name);
    }

    /** The sheet's activity: one line "<user> <EVENT> <count>" per user and event, sorted by user then event. */
    @GetMapping("/activity")
    public List<String> activity(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.activity(sheet.trim());
    }

    /** A claim's timeline: the audit lines about it as the file holds them, newest first. */
    @GetMapping("/claims/{id}/timeline")
    public List<String> claimTimeline(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id) {
        return service.claimTimeline(sheet.trim(), id);
    }
}
