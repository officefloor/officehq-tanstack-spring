package net.officefloor.hq.app.statements;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.constraints.Pattern;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Statements taken for people on a sheet: listed oldest first, taken from a person's row. */
@RestController
@RequestMapping("/api/sheets/{sheet}")
public class StatementController {

    /** A statement as the screen shows it: the sheet's today when taken (YYYY-MM-DD), the due-total then with two
     *  decimals (null: n/a) and how many claims counted. */
    public record StatementView(long id, long personId, String date, String dueTotal, int claims) {
        static StatementView of(Statement s) {
            return new StatementView(s.getId(), s.getPersonId(), s.getTakenOn().toString(),
                    s.getDueTotal() == null ? null : s.getDueTotal().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    s.getClaimCount());
        }
    }

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final StatementService service;

    public StatementController(StatementService service) {
        this.service = service;
    }

    @GetMapping("/statements")
    public List<StatementView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet).stream().map(StatementView::of).toList();
    }

    @PostMapping("/people/{personId}/statements")
    public StatementView take(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long personId,
                              HttpSession session) {
        return StatementView.of(service.take(sheet, CurrentUser.require(session), personId));
    }

    /** Cancel the person's last statement (steward only). */
    @DeleteMapping("/people/{personId}/statements/last")
    public StatementView cancel(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long personId,
                                HttpSession session) {
        return StatementView.of(service.cancel(sheet, CurrentUser.require(session), personId));
    }
}
