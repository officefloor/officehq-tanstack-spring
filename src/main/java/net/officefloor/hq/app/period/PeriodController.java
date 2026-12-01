package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheetId}/periods")
public class PeriodController {

    /** A period as entered: a name and a from and to date (YYYY-MM-DD), both inclusive; a blank
     *  from-date is the sheet's today. */
    public record PeriodRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) String name,
            String from,
            @NotNull String to,
            @jakarta.validation.constraints.Pattern(regexp = "\\s*(\\d{1,6})?\\s*") String cap) {
    }

    /** A generate of monthly periods: a from-date (blank: the sheet's today) and a to-date. */
    public record GenerateRequest(@NotBlank @Size(max = 200) String user, String from, @NotNull String to) {
    }

    /** A generate of a fiscal year's twelve monthly periods: the year yyyy of FY<yyyy>. */
    public record GenerateFiscalYearRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @jakarta.validation.constraints.Pattern(regexp = "\\s*\\d{4}\\s*") String year) {
    }

    /** How many periods a generate made. */
    public record GenerateView(int made) {
    }

    /** A close, made by the signed-in user. */
    public record CloseRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A period: its name, its from and to dates (YYYY-MM-DD), whether it is closed and the
     *  due-total fixed when it was closed (two decimals; null while open), with each person's due-total
     *  for it fixed then too (by person id; empty while open), and each person's carried figure fixed then. */
    public record PeriodView(long id, String name, String from, String to, boolean closed, String closedTotal,
            Map<Long, String> closedPersonTotals, boolean softClosed, Integer cap,
            Map<Long, String> closedPersonCarried, boolean locked) {
        static PeriodView of(Period p) {
            Map<Long, String> totals = new TreeMap<>();
            p.getClosedPersonTotals().forEach((person, total) -> totals.put(person, total.setScale(2).toPlainString()));
            Map<Long, String> carried = new TreeMap<>();
            p.getClosedPersonCarried().forEach((person, c) -> carried.put(person, c.setScale(2).toPlainString()));
            return new PeriodView(p.getId(), p.getName(), p.getFrom().toString(), p.getTo().toString(),
                    p.isClosed(), p.getClosedTotal() == null ? null : p.getClosedTotal().setScale(2).toPlainString(),
                    totals, p.isSoftClosed(), p.getCap(), carried, p.isLocked());
        }
    }

    private final PeriodService service;

    public PeriodController(PeriodService service) {
        this.service = service;
    }

    @GetMapping
    public List<PeriodView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodView add(@PathVariable String sheetId, @Valid @RequestBody PeriodRequest request) {
        return PeriodView.of(service.add(sheetId.trim(), request.user(), request.name(),
                blank(request.from()) ? null : date(request.from()), date(request.to()),
                blank(request.cap()) ? null : Integer.valueOf(request.cap().trim())));
    }

    /** Generate one period per calendar month between two dates, leaving out months already taken. */
    @PostMapping("/generate")
    public GenerateView generate(@PathVariable String sheetId, @Valid @RequestBody GenerateRequest request) {
        return new GenerateView(service.generate(sheetId.trim(), request.user(),
                blank(request.from()) ? null : date(request.from()), date(request.to())));
    }

    /** Generate the twelve monthly periods of a fiscal year, leaving out months already taken. */
    @PostMapping("/generate-fy")
    public GenerateView generateFiscalYear(@PathVariable String sheetId,
            @Valid @RequestBody GenerateFiscalYearRequest request) {
        return new GenerateView(service.generateFiscalYear(sheetId.trim(), request.user(),
                Integer.parseInt(request.year().trim())));
    }

    /** Roll a fiscal year over: generate the next one's periods and carry each person's open figure into it. */
    @PostMapping("/rollover")
    public GenerateView rollover(@PathVariable String sheetId, @Valid @RequestBody GenerateFiscalYearRequest request) {
        return new GenerateView(service.rollover(sheetId.trim(), request.user(),
                Integer.parseInt(request.year().trim())));
    }

    /** Undo the sheet's last rollover; refused for anyone but the steward who made it, on a later day, or
     *  when a claim belongs to a period it generated. */
    @PostMapping("/rollover/undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undoRollover(@PathVariable String sheetId, @Valid @RequestBody CloseRequest request) {
        service.undoRollover(sheetId.trim(), request.user());
    }

    /** Generate the four calendar quarters of a year (yyyy-Q1 to yyyy-Q4), leaving out any taken or overlapping. */
    @PostMapping("/generate-quarters")
    public GenerateView generateQuarters(@PathVariable String sheetId,
            @Valid @RequestBody GenerateFiscalYearRequest request) {
        return new GenerateView(service.generateQuarters(sheetId.trim(), request.user(),
                Integer.parseInt(request.year().trim())));
    }

    /** Close a period, fixing its due-total; refused when already closed. */
    @PostMapping("/{id}/close")
    public PeriodView close(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody CloseRequest request) {
        return PeriodView.of(service.close(sheetId.trim(), request.user(), id));
    }

    /** Soft-close a period, fixing its figures while its claims can still change. */
    @PostMapping("/{id}/soft-close")
    public PeriodView softClose(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody CloseRequest request) {
        return PeriodView.of(service.softClose(sheetId.trim(), request.user(), id));
    }

    /** Reopen a closed period, making its due-total live again; refused for anyone but a steward
     *  and for a period not closed. */
    @PostMapping("/{id}/reopen")
    public PeriodView reopen(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody CloseRequest request) {
        return PeriodView.of(service.reopen(sheetId.trim(), request.user(), id));
    }

    /** Lock a period so it cannot be reopened; refused for anyone but a steward and for a period already locked. */
    @PostMapping("/{id}/lock")
    public PeriodView lock(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody CloseRequest request) {
        return PeriodView.of(service.lock(sheetId.trim(), request.user(), id));
    }

    /** Unlock a locked period; refused for anyone but a steward and for a period not locked. */
    @PostMapping("/{id}/unlock")
    public PeriodView unlock(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody CloseRequest request) {
        return PeriodView.of(service.unlock(sheetId.trim(), request.user(), id));
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    private static LocalDate date(String text) {
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + text);
        }
    }
}
