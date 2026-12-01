package net.officefloor.hq.app.setting;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class PolicyViewController {

    /** A policy version as shown: its number, the setting it changed, its from-date (null: none, it
     *  counts from the start), its value (null: blank) and the count of claims whose policy version it is. */
    public record PolicyLineView(int number, String key, String from, String value, long claims) {
    }

    private final PolicyViewService service;

    public PolicyViewController(PolicyViewService service) {
        this.service = service;
    }

    @GetMapping("/policy-versions")
    public List<PolicyLineView> policyVersions(@PathVariable String sheetId) {
        return service.lines(sheetId.trim()).stream().map(l -> new PolicyLineView(l.version().getNumber(),
                l.version().getKey(), l.version().getFrom() == null ? null : l.version().getFrom().toString(),
                l.version().getValue(), l.claims())).toList();
    }
}
