package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
@RequestMapping("/api/sheets/{sheet}/periods")
@Validated
public class PeriodController {

    /** A period as the screen shows it; a closed one carries each person's fixed due-total for it. */
    public record PeriodView(Long id, String name, LocalDate from, LocalDate to, boolean closed,
            String closedTotal, Map<Long, String> personTotals) {
        static PeriodView of(Period p) {
            Map<Long, String> fixed = new LinkedHashMap<>();
            p.getPersonTotals().forEach((id, t) -> fixed.put(id, t.setScale(2).toPlainString()));
            return new PeriodView(p.getId(), p.getName(), p.getFromDate(), p.getToDate(), p.isClosed(),
                    p.getClosedTotal() == null ? null : p.getClosedTotal().setScale(2).toPlainString(), fixed);
        }
    }

    /** Who is acting on a period. */
    public record ByForm(@NotBlank @Size(max = 100) String by) {
    }

    /** The period form: a name (no spaces), and a from and to date (yyyy-mm-dd, inclusive). */
    public record PeriodForm(
            @NotBlank @Size(max = 100) @Pattern(regexp = "\\s*\\S+\\s*") String name,
            @NotBlank @Size(max = 20) String from,
            @NotBlank @Size(max = 20) String to,
            @NotBlank @Size(max = 100) String by) {

        static LocalDate date(String v, String field) {
            try {
                return LocalDate.parse(v.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be yyyy-mm-dd");
            }
        }
    }

    private final PeriodService service;

    public PeriodController(PeriodService service) {
        this.service = service;
    }

    @GetMapping
    public List<PeriodView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    public PeriodView add(@PathVariable @NotBlank @Size(max = 100) String sheet, @Valid @RequestBody PeriodForm body) {
        return PeriodView.of(service.add(sheet.trim(), body.name().trim(), PeriodForm.date(body.from(), "from"),
                PeriodForm.date(body.to(), "to"), body.by().trim()));
    }

    /** Close a period, fixing its due-total. */
    @PostMapping("/{name}/close")
    public PeriodView close(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @Valid @RequestBody ByForm body) {
        return PeriodView.of(service.close(sheet.trim(), name.trim(), body.by().trim()));
    }

    /** Reopen a closed period, making its due-total live again (a steward only). */
    @PostMapping("/{name}/reopen")
    public PeriodView reopen(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @Valid @RequestBody ByForm body) {
        return PeriodView.of(service.reopen(sheet.trim(), name.trim(), body.by().trim()));
    }
}
