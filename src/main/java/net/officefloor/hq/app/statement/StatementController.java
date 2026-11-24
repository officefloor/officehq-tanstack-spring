package net.officefloor.hq.app.statement;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Taking a statement for a person on a sheet. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/people/{personId}/statement")
public class StatementController {

    /** A statement as the screen shows it: the due-total (null when n/a), claims counted, date. */
    public record StatementView(long id, long personId, LocalDate date, String dueTotal, int claims) {
        static StatementView of(Statement s) {
            return new StatementView(s.getId(), s.getPersonId(), s.getTakenOn(),
                    s.getDueTotal() == null ? null : s.getDueTotal().setScale(2).toPlainString(), s.getClaimCount());
        }
    }

    private final StatementService service;

    public StatementController(StatementService service) {
        this.service = service;
    }

    /** What a statement is taken with: the date it is taken as of (none: now). */
    public record StatementInput(LocalDate asOf) {}

    @PostMapping
    public StatementView take(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody(required = false) StatementInput input) {
        return StatementView.of(service.take(sheetId, user.trim(), personId, input == null ? null : input.asOf()));
    }

    /** Cancels the person's last statement (a steward only). */
    @PostMapping("/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        service.cancelLast(sheetId, user.trim(), personId);
    }
}
