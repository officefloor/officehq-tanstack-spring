package net.officefloor.hq.app.statement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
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

    /** {@code asOf}, when given, is the date the statement is taken as of (on or before the
     *  sheet's today); null takes it now. */
    public record StatementRequest(@NotBlank @Size(max = 200) String user, LocalDate asOf) {
    }

    /** A person's statements: how many, and the last one's due-total (two decimals, null when n/a)
     *  and date; {@code lines} are each statement as "<date> <due-total>", oldest first (by date). */
    public record SummaryView(long personId, int count, String lastDueTotal, LocalDate lastDate, List<String> lines) {
        static SummaryView of(StatementService.Summary s) {
            return new SummaryView(s.personId(), s.count(), due(s.last()), s.last().getStatedOn(),
                    s.byDate().stream().map(st -> st.getStatedOn() + " " + (st.getDueTotal() == null ? "n/a" : due(st)))
                            .toList());
        }

        private static String due(Statement st) {
            return st.getDueTotal() == null ? null
                    : st.getDueTotal().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        }
    }

    private final StatementService service;
    private final AsOf asOf;
    private final HistoryService history;

    public StatementController(StatementService service, AsOf asOf, HistoryService history) {
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** Each person with a statement, with their count and last statement. */
    @GetMapping("/statements")
    public List<SummaryView> list(@PathVariable String sheetId) {
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return StatementService.summarise(history.listAsOf(sheetId.trim(), Statement.class, day).stream()
                    .sorted(Comparator.comparing(Statement::getId)).toList()).stream().map(SummaryView::of).toList();
        }
        return service.summaries(sheetId.trim()).stream().map(SummaryView::of).toList();
    }

    @PostMapping("/people/{personId}/statements")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void take(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody StatementRequest request) {
        service.take(sheetId.trim(), request.user().trim(), personId, request.asOf());
    }

    /** Cancel the person's last statement. */
    @PostMapping("/people/{personId}/statements/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody StatementRequest request) {
        service.cancelLast(sheetId.trim(), request.user().trim(), personId);
    }
}
