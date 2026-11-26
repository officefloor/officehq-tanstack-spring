package net.officefloor.hq.app.policy;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's policy versions report. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/policy-versions")
public class PolicyVersionsController {

    private final PolicyVersionsService versions;

    public PolicyVersionsController(PolicyVersionsService versions) {
        this.versions = versions;
    }

    /** One line {@code <version> <from or start> <key>=<value> <claims>} per policy version, oldest first. */
    @GetMapping
    public List<String> list(@PathVariable String sheetId) {
        return versions.lines(sheetId);
    }

    /** The policy versions, oldest first, each with the ids of its claims — for the CSV export. */
    @GetMapping("/rows")
    public List<PolicyVersionsService.VersionRow> rows(@PathVariable String sheetId) {
        return versions.rows(sheetId);
    }
}
