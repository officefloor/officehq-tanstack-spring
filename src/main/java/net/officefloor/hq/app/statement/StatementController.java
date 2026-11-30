package net.officefloor.hq.app.statement;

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

    /** A statement, taken by the signed-in user; as of a date (YYYY-MM-DD) when one is given, else now. */
    public record StatementRequest(@NotBlank @Size(max = 200) String user, LocalDate asOf) {
    }

    /** A person's statements: how many, the last one's due-total (two decimals, null when n/a) and date, and
     *  one line per statement, oldest first: its date and due-total (n/a when it was n/a). */
    public record StatementSummaryView(Long personId, int count, String lastDueTotal, String lastDate,
            List<String> lines) {
        static StatementSummaryView of(StatementService.Summary s) {
            return new StatementSummaryView(s.personId(), s.count(), total(s.last()),
                    s.last().getStatementDate().toString(),
                    s.byDate().stream().map(st -> st.getStatementDate() + " "
                            + (st.getDueTotal() == null ? "n/a" : total(st))).toList());
        }

        private static String total(Statement st) {
            return st.getDueTotal() == null ? null : st.getDueTotal().setScale(2).toPlainString();
        }
    }

    private final StatementService service;

    public StatementController(StatementService service) {
        this.service = service;
    }

    /** Each person's statement summary (only those with a statement). */
    @GetMapping("/statements")
    public List<StatementSummaryView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(StatementSummaryView::of).toList();
    }

    /** Take a statement for the person; nothing to answer (the summaries and claims are re-read). */
    @PostMapping("/people/{personId}/statements")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void take(@PathVariable String sheetId, @PathVariable Long personId,
            @Valid @RequestBody StatementRequest request) {
        service.take(sheetId.trim(), request.user(), personId, request.asOf());
    }

    /** Cancel the person's last statement; nothing to answer (the summaries and claims are re-read). */
    @PostMapping("/people/{personId}/statements/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String sheetId, @PathVariable Long personId,
            @Valid @RequestBody StatementRequest request) {
        service.cancel(sheetId.trim(), request.user(), personId);
    }
}
