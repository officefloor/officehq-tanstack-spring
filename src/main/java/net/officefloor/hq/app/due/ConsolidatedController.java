package net.officefloor.hq.app.due;

import jakarta.validation.constraints.NotBlank;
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
    public record ConsolidatedView(int people, String total, String overdueTotal) {
    }

    private final ConsolidatedService service;

    public ConsolidatedController(ConsolidatedService service) {
        this.service = service;
    }

    @GetMapping
    public ConsolidatedView get(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        Consolidated c = service.consolidated(sheet.strip());
        return new ConsolidatedView(c.people(), c.total().setScale(2).toPlainString(),
                c.overdueTotal().setScale(2).toPlainString());
    }
}
