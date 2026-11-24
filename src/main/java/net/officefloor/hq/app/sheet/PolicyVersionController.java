package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.history.AsOf;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's policy versions, oldest first, each with the count of claims it is the policy
 *  version of. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/policy-versions")
public class PolicyVersionController {

    private final PolicyVersionService service;
    private final AsOf asOf;

    public PolicyVersionController(PolicyVersionService service, AsOf asOf) {
        this.service = service;
        this.asOf = asOf;
    }

    @GetMapping
    public List<PolicyVersionService.VersionCount> versions(@PathVariable String sheetId) {
        String id = sheetId.trim();
        LocalDate day = asOf.date().orElse(null);
        return day != null ? service.versionsAsOf(id, day) : service.versions(id);
    }

    /** The sheet's policy versions as a CSV file (see {@link PolicyVersionService#csv}). */
    @GetMapping(value = "/export", produces = "text/csv")
    public String export(@PathVariable String sheetId) {
        return service.csv(sheetId.trim());
    }
}
