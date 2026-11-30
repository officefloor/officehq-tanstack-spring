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
    public record ConsolidatedView(int people, String dueTotal, String overdueTotal) {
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
        return new ConsolidatedView(c.people(), c.dueTotal().toPlainString(), c.overdueTotal().toPlainString());
    }
}
