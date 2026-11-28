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
            String closedTotal, Map<Long, String> personTotals, boolean soft, Integer cap,
            Map<Long, String> personCarried, Map<Long, String> personOpenings, boolean locked) {
        static PeriodView of(Period p) {
            Map<Long, String> fixed = new LinkedHashMap<>();
            p.getPersonTotals().forEach((id, t) -> fixed.put(id, t.setScale(2).toPlainString()));
            Map<Long, String> carried = new LinkedHashMap<>();
            p.getPersonCarried().forEach((id, t) -> carried.put(id, t.setScale(2).toPlainString()));
            Map<Long, String> openings = new LinkedHashMap<>();
            p.getPersonOpenings().forEach((id, t) -> openings.put(id, t.setScale(2).toPlainString()));
            return new PeriodView(p.getId(), p.getName(), p.getFromDate(), p.getToDate(), p.isClosed(),
                    p.getClosedTotal() == null ? null : p.getClosedTotal().setScale(2).toPlainString(), fixed,
                    p.isSoft(), p.getCap(), carried, openings, p.isLocked());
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
            @Size(max = 20) String cap,
            @NotBlank @Size(max = 100) String by) {

        /** The cap: blank for none, else a whole number of at least 1. */
        Integer capValue() {
            if (cap == null || cap.isBlank()) {
                return null;
            }
            String v = cap.trim();
            if (!v.matches("\\d{1,9}") || Integer.parseInt(v) < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cap must be a whole number of at least 1");
            }
            return Integer.parseInt(v);
        }

        static LocalDate date(String v, String field) {
            try {
                return LocalDate.parse(v.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be yyyy-mm-dd");
            }
        }
    }

    private final PeriodService service;
    private final net.officefloor.hq.app.sheet.SheetService sheets;

    public PeriodController(PeriodService service, net.officefloor.hq.app.sheet.SheetService sheets) {
        this.service = service;
        this.sheets = sheets;
    }

    @GetMapping
    public List<PeriodView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    public PeriodView add(@PathVariable @NotBlank @Size(max = 100) String sheet, @Valid @RequestBody PeriodForm body) {
        return PeriodView.of(service.add(sheet.trim(), body.name().trim(), PeriodForm.date(body.from(), "from"),
                PeriodForm.date(body.to(), "to"), body.capValue(), body.by().trim()));
    }

    /** The generate form: a from and to date (yyyy-mm-dd; blank: the sheet's today). */
    public record GenerateForm(@Size(max = 20) String from, @Size(max = 20) String to,
            @NotBlank @Size(max = 100) String by) {
    }

    /** How many periods a generate made. */
    public record Generated(int made) {
    }

    /** Generate one period per calendar month between two dates. */
    @PostMapping("/generate")
    @net.officefloor.hq.app.role.ViewerGoesThrough
    public Generated generate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody GenerateForm body) {
        String id = sheet.trim();
        LocalDate today = sheets.today(id);
        LocalDate from = body.from() == null || body.from().isBlank() ? today : PeriodForm.date(body.from(), "from");
        LocalDate to = body.to() == null || body.to().isBlank() ? today : PeriodForm.date(body.to(), "to");
        return new Generated(service.generate(id, from, to, body.by().trim()));
    }

    /** The generate-fiscal-year form: a year (yyyy). */
    public record GenerateFyForm(@NotBlank @Size(max = 10) @Pattern(regexp = "\\s*\\d{4}\\s*") String year,
            @NotBlank @Size(max = 100) String by) {
    }

    /**
     * Generate the twelve monthly periods of fiscal year FY&lt;year&gt;: from the first day of the sheet's
     * fiscal start month in that year, exactly as the period generator does.
     */
    @PostMapping("/generate-fy")
    public Generated generateFy(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody GenerateFyForm body) {
        String id = sheet.trim();
        int month = sheets.settings(id).fiscalStartMonth();
        java.time.YearMonth first = java.time.YearMonth.of(Integer.parseInt(body.year().trim()), month);
        return new Generated(service.generate(id, first.atDay(1), first.plusMonths(11).atEndOfMonth(),
                body.by().trim()));
    }

    /** The rollover form: the fiscal year to roll over (yyyy). */
    public record RolloverForm(@NotBlank @Size(max = 10) @Pattern(regexp = "\\s*\\d{4}\\s*") String year,
            @NotBlank @Size(max = 100) String by) {
    }

    /** Roll fiscal year FY&lt;year&gt; over into the next (a steward only). */
    @PostMapping("/rollover")
    public Generated rollover(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody RolloverForm body) {
        return new Generated(service.rollover(sheet.trim(), Integer.parseInt(body.year().trim()), body.by().trim()));
    }

    /** Undo the sheet's last rollover (the steward who made it, the same sheet-today). */
    @PostMapping("/rollover/undo")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void undoRollover(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody ByForm body) {
        service.undoRollover(sheet.trim(), body.by().trim());
    }

    /** The generate-quarters form: a year (yyyy). */
    public record GenerateQuartersForm(@NotBlank @Size(max = 10) @Pattern(regexp = "\\s*\\d{4}\\s*") String year,
            @NotBlank @Size(max = 100) String by) {
    }

    /** Generate the four calendar quarters of a year, named yyyy-Q1 to yyyy-Q4. */
    @PostMapping("/generate-quarters")
    public Generated generateQuarters(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody GenerateQuartersForm body) {
        return new Generated(service.generateQuarters(sheet.trim(), Integer.parseInt(body.year().trim()),
                body.by().trim()));
    }

    /** Close a period, fixing its due-total. */
    @PostMapping("/{name}/close")
    public PeriodView close(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @Valid @RequestBody ByForm body) {
        return PeriodView.of(service.close(sheet.trim(), name.trim(), body.by().trim()));
    }

    /** Soft-close an open period, fixing its figures while its claims stay changeable. */
    @PostMapping("/{name}/soft-close")
    public PeriodView softClose(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @Valid @RequestBody ByForm body) {
        return PeriodView.of(service.softClose(sheet.trim(), name.trim(), body.by().trim()));
    }

    /** Reopen a closed period, making its due-total live again (a steward only). */
    @PostMapping("/{name}/reopen")
    public PeriodView reopen(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @Valid @RequestBody ByForm body) {
        return PeriodView.of(service.reopen(sheet.trim(), name.trim(), body.by().trim()));
    }

    /** Lock a period so it cannot be reopened (a steward only). */
    @PostMapping("/{name}/lock")
    public PeriodView lock(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @Valid @RequestBody ByForm body) {
        return PeriodView.of(service.lock(sheet.trim(), name.trim(), body.by().trim()));
    }

    /** Unlock a locked period (a steward only). */
    @PostMapping("/{name}/unlock")
    public PeriodView unlock(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String name, @Valid @RequestBody ByForm body) {
        return PeriodView.of(service.unlock(sheet.trim(), name.trim(), body.by().trim()));
    }
}
