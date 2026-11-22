package net.officefloor.hq.app.statement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class StatementController {

    /** Who takes a statement. */
    public record StatementRequest(@NotBlank @Size(max = 100) String user, LocalDate asOf) {
    }

    /** A person's statements: how many, the last one's due-total ("n/a" where unknown) and its date. */
    public record SummaryView(int count, String dueTotal, LocalDate date, List<LineView> lines) {
        static SummaryView of(StatementService.Summary s) {
            return new SummaryView(s.count(), money(s.lastDueTotal()), s.lastDate(),
                    s.lines().stream().map(l -> new LineView(l.date(), money(l.dueTotal()))).toList());
        }
    }

    /** One statement still standing: its date and due-total ("n/a" where unknown). */
    public record LineView(LocalDate date, String dueTotal) {
    }

    private static String money(java.math.BigDecimal v) {
        return v == null ? "n/a" : v.setScale(2).toPlainString();
    }

    private final StatementService service;
    private final RollupService rollup;

    public StatementController(StatementService service, RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
    }

    /** Each person's statement summary, by person id; a person with none is left out. */
    @GetMapping("/statements")
    public Map<Long, SummaryView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        Map<Long, SummaryView> out = new LinkedHashMap<>();
        service.summaries(sheet).forEach((id, s) -> out.put(id, SummaryView.of(s)));
        return out;
    }

    /** Takes a statement for the person. */
    @PostMapping("/people/{personId}/statement")
    @ResponseStatus(HttpStatus.CREATED)
    public SummaryView take(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid StatementRequest request) {
        Statement s = rollup.change(sheet, request.user(), () -> service.take(sheet, request.user(), personId, request.asOf()));
        return SummaryView.of(service.summaries(sheet).get(s.getPersonId()));
    }

    /** Cancels the person's last statement (a steward only); answers the person's summary now. */
    @PostMapping("/people/{personId}/statement/cancel")
    public SummaryView cancel(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid StatementRequest request) {
        Statement s = rollup.change(sheet, request.user(), () -> service.cancelLast(sheet, request.user(), personId));
        StatementService.Summary now = service.summaries(sheet).get(s.getPersonId());
        return now == null ? new SummaryView(0, "", null, List.of()) : SummaryView.of(now);
    }
}
