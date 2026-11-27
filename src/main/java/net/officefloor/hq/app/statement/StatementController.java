package net.officefloor.hq.app.statement;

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
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class StatementController {

    /** A statement as the screen shows it: the due-total with two decimals, or n/a. */
    public record StatementView(Long id, Long personId, String dueTotal, int claims, LocalDate date) {
        static StatementView of(Statement s) {
            return new StatementView(s.getId(), s.getPersonId(),
                    s.getDueTotal() == null ? "n/a" : s.getDueTotal().setScale(2).toPlainString(), s.getClaims(),
                    s.getDate());
        }
    }

    /** Who is acting on a statement. */
    public record ByForm(@NotBlank @Size(max = 100) String by) {
    }

    /** Who is taking a statement, and the date it is taken as of (blank: now). */
    public record TakeForm(@NotBlank @Size(max = 100) String by, @Size(max = 20) String asOf) {

        LocalDate asOfValue() {
            if (asOf == null || asOf.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(asOf.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the date must be yyyy-mm-dd");
            }
        }
    }

    private final StatementService service;

    public StatementController(StatementService service) {
        this.service = service;
    }

    /** Every statement taken on the sheet, in the order taken. */
    @GetMapping("/statements")
    public List<StatementView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(StatementView::of).toList();
    }

    @PostMapping("/people/{personId}/statement")
    public StatementView take(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @Valid @RequestBody TakeForm body) {
        return StatementView.of(service.take(sheet.trim(), personId, body.by().trim(), body.asOfValue()));
    }

    /** Cancel the person's last statement (a steward). */
    @PostMapping("/people/{personId}/statement/cancel")
    public StatementView cancel(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @Valid @RequestBody ByForm body) {
        return StatementView.of(service.cancel(sheet.trim(), personId, body.by().trim()));
    }
}
