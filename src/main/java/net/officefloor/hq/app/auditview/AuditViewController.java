package net.officefloor.hq.app.auditview;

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

    /**
     * The sheet's audit lines, newest first; with a name, only the lines about that person, then
     * the matching lines of the sheet's descendants, then those of the sheet the person came from.
     */
    @GetMapping("/audit")
    public List<String> lines(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestParam(required = false, defaultValue = "") @Size(max = 100) String name) {
        return service.lines(sheet, name);
    }

    /** The claim's timeline: the audit lines about it, newest first, as the file holds them. */
    @GetMapping("/people/{personId}/claims/{id}/timeline")
    public List<String> claimTimeline(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable Long personId, @PathVariable Long id) {
        return service.claimTimeline(sheet, personId, id);
    }

    /** The sheet's activity: one line "<user> <EVENT> <count>" per user and event, by user then event. */
    @GetMapping("/activity")
    public List<String> activity(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.activity(sheet);
    }
}
