package net.officefloor.hq.app.rollup;

import java.time.LocalDate;
import net.officefloor.hq.app.history.AsOfFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class ConsolidatedController {

    /** The figures as the screen shows them: due and overdue totals as two-decimal text. */
    public record ConsolidatedView(int people, String dueTotal, String overdueTotal,
            java.util.Map<String, String> gradeDueTotals, java.util.Map<String, Integer> statusCounts, int overdueCount,
            String settledTotal, String openTotal, String cutTotal) {
    }

    private final ConsolidatedService service;

    public ConsolidatedController(ConsolidatedService service) {
        this.service = service;
    }

    /** The sheet's consolidated figures, over it and all its descendants; with an as-of date, every sheet
     *  of the tree as it stood at the end of that date. */
    @GetMapping("/{id}/consolidated")
    public ConsolidatedView consolidated(@PathVariable String id,
            @RequestHeader(name = AsOfFilter.HEADER, required = false) String asOfHeader) {
        LocalDate asOf = AsOfFilter.asOf(asOfHeader);
        ConsolidatedService.Consolidated c = asOf == null ? service.of(id.trim()) : service.of(id.trim(), asOf);
        return new ConsolidatedView(c.people(), c.dueTotal().toPlainString(), c.overdueTotal().toPlainString(),
                c.gradeDueTotals().entrySet().stream().collect(java.util.stream.Collectors.toMap(
                        java.util.Map.Entry::getKey, e -> e.getValue().toPlainString(), (a, b) -> a,
                        java.util.LinkedHashMap::new)),
                c.statusCounts(), c.overdueCount(), c.settledTotal().toPlainString(),
                c.openTotal().toPlainString(), c.cutTotal().toPlainString());
    }

    /** Compare the sheet with another, by grade: {@code <grade> <this> <other>} per line; no lines
     *  when the other sheet does not exist. */
    @GetMapping("/{id}/compare")
    public java.util.List<String> compare(@PathVariable String id,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "") String other) {
        String o = other.trim();
        return o.isEmpty() ? java.util.List.of() : service.compare(id.trim(), o);
    }
}
