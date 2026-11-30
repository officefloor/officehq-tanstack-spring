package net.officefloor.hq.app.rollup;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class ConsolidatedController {

    /** The figures as the screen shows them: due and overdue totals as two-decimal text. */
    public record ConsolidatedView(int people, String dueTotal, String overdueTotal) {
    }

    private final ConsolidatedService service;

    public ConsolidatedController(ConsolidatedService service) {
        this.service = service;
    }

    /** The sheet's consolidated figures, over it and all its descendants. */
    @GetMapping("/{id}/consolidated")
    public ConsolidatedView consolidated(@PathVariable String id) {
        ConsolidatedService.Consolidated c = service.of(id.trim());
        return new ConsolidatedView(c.people(), c.dueTotal().toPlainString(), c.overdueTotal().toPlainString());
    }
}
