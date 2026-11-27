package net.officefloor.hq.app.role;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}/delegations")
@Validated
public class DelegationController {

    /** A delegation as the screen shows it. */
    public record DelegationView(Long id, String user, String from, String to, String steward) {
        static DelegationView of(Delegation d) {
            return new DelegationView(d.getId(), d.getUserName(), d.getFromDate().toString(),
                    d.getToDate().toString(), d.getSteward());
        }
    }

    /** The delegate form: the user, a from-date (blank: the sheet's today) and a to-date. */
    public record DelegateForm(
            @NotBlank @Size(max = 100) String user,
            @Size(max = 20) String from,
            @Size(max = 20) String to,
            @NotBlank @Size(max = 100) String by) {
    }

    private final DelegationService service;

    public DelegationController(DelegationService service) {
        this.service = service;
    }

    @GetMapping
    public List<DelegationView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(DelegationView::of).toList();
    }

    @PostMapping
    public DelegationView delegate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody DelegateForm body) {
        return DelegationView.of(service.delegate(sheet.trim(), body.user().trim(), date(body.from(), "from"),
                date(body.to(), "to"), body.by().trim()));
    }

    private static LocalDate date(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be yyyy-mm-dd");
        }
    }
}
