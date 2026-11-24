package net.officefloor.hq.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's activity: per user and event in its audit lines, {@code <user> <EVENT> <count>},
 *  sorted by user then event. It reads the audit file; it keeps no record of its own. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/activity")
public class ActivityController {

    private final Audit audit;

    public ActivityController(Audit audit) {
        this.audit = audit;
    }

    @GetMapping
    public List<String> activity(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return audit.activityFor(sheetId);
    }
}
