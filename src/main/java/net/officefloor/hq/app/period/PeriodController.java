package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's periods: listing them and adding one. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/periods")
public class PeriodController {

    /** A period as the screen shows it: its name and its dates as YYYY-MM-DD. */
    public record PeriodView(long id, String name, LocalDate from, LocalDate to, boolean closed, boolean soft, String closedTotal,
            Map<Long, String> personTotals) {
        static PeriodView of(Period p) {
            Map<Long, String> byPerson = new TreeMap<>();
            p.getPersonTotals().forEach((person, total) -> byPerson.put(person, total.setScale(2).toPlainString()));
            return new PeriodView(p.getId(), p.getName(), p.getFromDate(), p.getToDate(), p.isClosed(), p.isSoftClosed(),
                    p.getClosedTotal() == null ? null : p.getClosedTotal().setScale(2).toPlainString(), byPerson);
        }
    }

    /** A name is required (no spaces inside: it is a single word in the audit and the row's id);
     *  the from-date may be missing (the sheet's today), the to-date is required. */
    public record PeriodRequest(
            @NotBlank @Size(max = 200) @Pattern(regexp = "\\s*[A-Za-z0-9_.-]+\\s*") String name,
            LocalDate from,
            @NotNull LocalDate to) {}

    private final PeriodService service;

    public PeriodController(PeriodService service) {
        this.service = service;
    }

    @GetMapping
    public List<PeriodView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.list(sheetId, user.trim()).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    public PeriodView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PeriodRequest body) {
        return PeriodView.of(service.add(sheetId, user.trim(), body.name(), body.from(), body.to()));
    }

    /** The generate form: the from-date may be missing (the sheet's today), the to-date is required. */
    public record GenerateRequest(LocalDate from, @NotNull LocalDate to) {}

    /** How many monthly periods were made. */
    public record GenerateView(int count, List<PeriodView> periods) {}

    /** Generates one period per calendar month between the dates; refused (400) when the to-date
     *  is before the from-date. */
    @PostMapping("/generate")
    public GenerateView generate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid GenerateRequest body) {
        List<PeriodView> made = service.generate(sheetId, user.trim(), body.from(), body.to()).stream()
                .map(PeriodView::of).toList();
        return new GenerateView(made.size(), made);
    }

    /** Closes the period, fixing its due-total; refused (409) when it is already closed. */
    @PostMapping("/{id}/close")
    public PeriodView close(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return PeriodView.of(service.close(sheetId, user.trim(), id));
    }

    /** Soft-closes the period, fixing its figures while its claims may still change; refused (409)
     *  when it is already closed or soft-closed. */
    @PostMapping("/{id}/soft-close")
    public PeriodView softClose(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return PeriodView.of(service.softClose(sheetId, user.trim(), id));
    }

    /** Reopens a closed period, its due-total live again; only a steward may (403), and refused
     *  (409) when it is not closed. */
    @PostMapping("/{id}/reopen")
    public PeriodView reopen(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return PeriodView.of(service.reopen(sheetId, user.trim(), id));
    }
}
