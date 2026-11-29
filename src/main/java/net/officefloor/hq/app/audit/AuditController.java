package net.officefloor.hq.app.audit;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The audit viewer: the sheet's audit lines as the file holds them, newest first, optionally about one person. */
@RestController
@RequestMapping("/api/sheets/{sheet}/audit")
public class AuditController {

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final AuditViewService service;

    public AuditController(AuditViewService service) {
        this.service = service;
    }

    @GetMapping
    public List<String> lines(@PathVariable @Pattern(regexp = ID) String sheet,
                              @RequestParam(name = "name", required = false, defaultValue = "") String name,
                              HttpSession session) {
        CurrentUser.require(session);
        return service.lines(sheet, name);
    }

    /** The sheet's activity: one line {@code <user> <EVENT> <count>} per user and event, by user then event. */
    @GetMapping("/activity")
    public List<String> activity(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.activity(sheet);
    }

    /** A claim's timeline: the audit lines about it, newest first, as the file holds them. */
    @GetMapping("/claims/{id}")
    public ResponseEntity<List<String>> claimTimeline(@PathVariable @Pattern(regexp = ID) String sheet,
                                                      @PathVariable long id, HttpSession session) {
        CurrentUser.require(session);
        return ResponseEntity.of(service.claimTimeline(sheet, id));
    }
}
