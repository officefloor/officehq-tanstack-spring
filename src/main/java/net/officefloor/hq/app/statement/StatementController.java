package net.officefloor.hq.app.statement;

import net.officefloor.hq.app.role.RoleService;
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

/** The statements on a sheet: each person's summed up, and taking one for a person. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class StatementController {

    /** Who is taking the statement, and the date it is taken as of (none: now). */
    public record StatementForm(@NotBlank @Size(max = 100) String user, LocalDate asOf) {}

    /** A person's statements: how many, and the last one's due-total (null: n/a) and date. */
    public record SummaryView(Long personId, int count, String lastDueTotal, LocalDate lastDate, List<LineView> lines) {
        static SummaryView of(StatementService.Summary s) {
            return new SummaryView(s.personId(), s.count(),
                    s.lastDueTotal() == null ? null : s.lastDueTotal().toPlainString(), s.lastDate(),
                    s.lines().stream().map(LineView::of).toList());
        }
    }

    /** One statement still standing, oldest first: its date and due-total (null: n/a). */
    public record LineView(LocalDate date, String dueTotal) {
        static LineView of(StatementService.Line l) {
            return new LineView(l.date(), l.dueTotal() == null ? null : l.dueTotal().toPlainString());
        }
    }

    /** A statement just taken. */
    public record StatementView(Long id, Long personId, String dueTotal, LocalDate date) {
        static StatementView of(Statement s) {
            return new StatementView(s.getId(), s.getPersonId(),
                    s.getDueTotal() == null ? null : s.getDueTotal().toPlainString(), s.getStatedOn());
        }
    }

    private final StatementService service;

    private final RoleService roles;

    public StatementController(StatementService service, RoleService roles) {
        this.roles = roles;
        this.service = service;
    }

    @GetMapping("/statements")
    public List<SummaryView> list(@PathVariable String sheetId) {
        return service.summaries(sheetId).stream().map(SummaryView::of).toList();
    }

    @PostMapping("/people/{personId}/statements")
    @ResponseStatus(HttpStatus.CREATED)
    public StatementView take(@PathVariable String sheetId, @PathVariable Long personId,
                              @Valid @RequestBody StatementForm form) {
        roles.requireEditor(sheetId, form.user());
        return StatementView.of(form.asOf() == null
                ? service.take(sheetId, form.user(), personId)
                : service.takeAsOf(sheetId, form.user(), personId, form.asOf()));
    }

    @PostMapping("/people/{personId}/statements/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String sheetId, @PathVariable Long personId,
                       @Valid @RequestBody StatementForm form) {
        roles.requireEditor(sheetId, form.user());
        service.cancelLast(sheetId, form.user(), personId);
    }
}
