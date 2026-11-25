package net.officefloor.hq.app.role;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's delegations of the steward role: list them, and delegate (stewards only, else 403). */
@RestController
@RequestMapping("/api/sheets/{sheetId}/delegations")
public class DelegationController {

    /** A delegation as the form submits it: the user given the role, and the dates (blank: the sheet's today). */
    public record DelegationForm(
            @NotBlank @Size(max = 100) String name,
            LocalDate from,
            LocalDate to,
            @NotBlank @Size(max = 100) String user) {}

    public record DelegationView(Long id, String user, String delegator, LocalDate from, LocalDate to) {
        static DelegationView of(Delegation d) {
            return new DelegationView(d.getId(), d.getUser(), d.getDelegator(), d.getFrom(), d.getTo());
        }
    }

    private final RoleService service;

    public DelegationController(RoleService service) {
        this.service = service;
    }

    @GetMapping
    public List<DelegationView> list(@PathVariable String sheetId) {
        return service.delegations(sheetId).stream().map(DelegationView::of).toList();
    }

    @PostMapping
    public DelegationView delegate(@PathVariable String sheetId, @Valid @RequestBody DelegationForm form) {
        return DelegationView.of(service.delegate(sheetId, form.user(), form.name(), form.from(), form.to()));
    }
}
