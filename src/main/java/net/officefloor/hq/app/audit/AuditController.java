package net.officefloor.hq.app.audit;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The audit viewer: the sheet's audit lines as the file holds them, newest first. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/audit")
public class AuditController {

    private final AuditViewService audit;

    public AuditController(AuditViewService audit) {
        this.audit = audit;
    }

    /**
     * Every line of the sheet, or with {@code person} only the lines about that person, then
     * those of each descendant sheet in id order, then, for a person transferred in, the lines about
     * them from the sheet they came from.
     */
    @GetMapping
    public List<String> list(@PathVariable String sheetId,
            @RequestParam(name = "person", required = false) String person) {
        return audit.list(sheetId, person);
    }

    /**
     * The sheet's activity: for every user and every event in the sheet's audit lines, one line
     * {@code <user> <EVENT> <count>}, sorted by user then event.
     */
    @GetMapping("/activity")
    public List<String> activity(@PathVariable String sheetId) {
        return audit.activity(sheetId);
    }

    /** A claim's timeline: the audit lines about it, newest first, as the file holds them. */
    @GetMapping("/claims/{claimId}")
    public List<String> claimTimeline(@PathVariable String sheetId, @PathVariable Long claimId) {
        return audit.claimTimeline(sheetId, claimId);
    }
}
