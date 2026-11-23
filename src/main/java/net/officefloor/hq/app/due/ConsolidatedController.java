package net.officefloor.hq.app.due;

import jakarta.validation.constraints.NotBlank;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import jakarta.validation.constraints.Size;
import net.officefloor.hq.app.due.ConsolidatedService.Consolidated;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/consolidated")
@Validated
public class ConsolidatedController {

    /** The consolidated figures over the sheet and all its descendants. */
    public record ConsolidatedView(int people, String total, String overdueTotal, Map<String, String> grades,
            Map<String, Integer> statuses, int overdueCount, String settledTotal, String openTotal, String cutTotal) {
    }

    private final ConsolidatedService service;

    public ConsolidatedController(ConsolidatedService service) {
        this.service = service;
    }

    @GetMapping
    public ConsolidatedView get(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        Consolidated c = service.consolidated(sheet.strip());
        Map<String, String> grades = new LinkedHashMap<>();
        c.grades().forEach((g, v) -> grades.put(g.name(), v.setScale(2, RoundingMode.HALF_UP).toPlainString()));
        Map<String, Integer> statuses = new LinkedHashMap<>();
        c.statuses().forEach((s, n) -> statuses.put(s.name(), n));
        return new ConsolidatedView(c.people(), c.total().setScale(2).toPlainString(),
                c.overdueTotal().setScale(2).toPlainString(), grades, statuses, c.overdueCount(),
                c.settledTotal().setScale(2).toPlainString(), c.openTotal().setScale(2).toPlainString(),
                c.cutTotal().setScale(2).toPlainString());
    }
}
