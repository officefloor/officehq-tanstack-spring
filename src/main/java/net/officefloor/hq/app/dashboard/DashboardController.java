package net.officefloor.hq.app.dashboard;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The steward's dashboard. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets")
@Validated
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    /**
     * The PENDING, REVIEW and overdue counts over the sheet and all its descendants, for a steward; all null for anyone else. Under an
     * as-of date (see AsOfFilter) the counts and the role are those of that date.
     */
    @GetMapping("/{id}/dashboard")
    public DashboardService.Dashboard dashboard(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.dashboard(id, user.isBlank() ? "?" : user.trim());
    }
}
