package net.officefloor.hq.app.statement;

import net.officefloor.hq.app.access.AccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class StatementController {

    /** Who takes the statement, and the date it is taken as of (null: now). */
    public record StatementRequest(@NotBlank @Size(max = 200) String user, LocalDate asOf) {
    }

    /** A statement as the screen shows it. */
    public record StatementView(long id, long personId, LocalDate date, String dueTotal, int claims) {
        static StatementView of(Statement s) {
            return new StatementView(s.getId(), s.getPersonId(), s.getTakenOn(), s.getDueTotal(), s.getClaims());
        }
    }

    private final StatementService service;
    private final AccessService access;

    public StatementController(StatementService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's statements, oldest first. */
    @GetMapping("/statements")
    public List<StatementView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(StatementView::of).toList();
    }

    /** Take a statement for a person on the sheet, now or as of a date on or before the sheet's today. */
    @PostMapping("/people/{personId}/statements")
    @ResponseStatus(HttpStatus.CREATED)
    public StatementView take(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody StatementRequest request) {
        access.requireEditor(sheetId, request.user());
        return StatementView.of(service.take(sheetId, personId, request.asOf(), request.user()));
    }

    /** Cancel a person's last statement: a steward only. */
    @PostMapping("/people/{personId}/statements/cancel")
    public StatementView cancel(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody StatementRequest request) {
        access.requireEditor(sheetId, request.user());
        access.requireSteward(sheetId, request.user(), "Only a steward can cancel a statement");
        return StatementView.of(service.cancel(sheetId, personId, request.user()));
    }
}
