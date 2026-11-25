package net.officefloor.hq.app.rate;

import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's rates: list them, and set a grade's rate. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    /**
     * A rate as the form submits it: a percent, 0.00 or more, with at most two decimals (else 400),
     * an optional from-date (none: in force from the beginning of time) and an optional to-date
     * (none: no end; before the from-date: 400).
     */
    public record RateForm(
            @NotNull @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal pct,
            LocalDate from,
            LocalDate to,
            @NotBlank @Size(max = 100) String user) {}

    /**
     * A rate; {@code from} is its from-date, or null when it applies from the beginning of time;
     * {@code to} its to-date, or null when it has no end.
     */
    public record RateView(String grade, LocalDate from, LocalDate to, String pct) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getFrom(), r.getTo(), r.getPct().toPlainString());
        }
    }

    private final RateService service;

    private final RoleService roles;

    public RateController(RateService service, RoleService roles) {
        this.roles = roles;
        this.service = service;
    }

    @GetMapping
    public List<RateView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(RateView::of).toList();
    }

    @PutMapping("/{grade}")
    public RateView set(@PathVariable String sheetId,
                        @PathVariable String grade,
                        @Valid @RequestBody RateForm form) {
        roles.requireEditor(sheetId, form.user());
        if (!grade.matches("[ABC]")) {
            throw new UnknownGradeException(grade);
        }
        return RateView.of(service.set(sheetId, form.user(), grade, form.from(), form.to(), form.pct()));
    }

    /** Two users setting a grade's first rate for a from-date at once: the loser is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void raced() {}

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    static class UnknownGradeException extends RuntimeException {
        UnknownGradeException(String grade) {
            super("No grade " + grade);
        }
    }
}
