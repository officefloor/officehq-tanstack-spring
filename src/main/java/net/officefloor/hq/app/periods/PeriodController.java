package net.officefloor.hq.app.periods;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's periods: added from the screen, each a name and an inclusive from and to date. */
@RestController
@RequestMapping("/api/sheets/{sheet}/periods")
public class PeriodController {

    /** A period as the screen shows it, its dates as YYYY-MM-DD; when closed, its due-total and each person's (by
     *  person id) fixed then. */
    public record PeriodView(long id, String name, String from, String to, boolean closed, String closedTotal,
                             Map<Long, String> closedFigures, boolean softClosed, Integer cap,
                             Map<Long, String> closedCarried, Map<Long, String> openings, boolean locked) {
        static PeriodView of(Period p) {
            Map<Long, String> figures = new TreeMap<>();
            p.getClosedFigures().forEach((person, f) -> figures.put(person, f.setScale(2).toPlainString()));
            Map<Long, String> carried = new TreeMap<>();
            p.getClosedCarried().forEach((person, f) -> carried.put(person, f.setScale(2).toPlainString()));
            Map<Long, String> openings = new TreeMap<>();
            p.getOpenings().forEach((person, f) -> openings.put(person, f.setScale(2).toPlainString()));
            return new PeriodView(p.getId(), p.getName(), p.getFrom().toString(), p.getTo().toString(), p.isClosed(),
                    p.getClosedTotal() == null ? null : p.getClosedTotal().setScale(2).toPlainString(), figures,
                    p.isSoftClosed(), p.getCap(), carried, openings, p.isLocked());
        }
    }

    /** A name of letters, digits, '.', '_' or '-' (it names the period's row); a blank from-date takes the sheet's today. */
    public record PeriodForm(@NotBlank @Size(max = 100) @Pattern(regexp = "\\s*[A-Za-z0-9._-]+\\s*") String name,
                             @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
                             @NotNull @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String to,
                             @Pattern(regexp = "\\s*(0*[1-9]\\d{0,8})?\\s*") String cap) {
        /** The cap on open claims per person: a whole number of at least 1; blank for none. */
        Integer capValue() { return cap == null || cap.isBlank() ? null : Integer.valueOf(cap.trim()); }
        LocalDate fromValue() { return from == null || from.isBlank() ? null : date(from); }
        LocalDate toValue() { return date(to); }

        private static LocalDate date(String s) {
            try {
                return LocalDate.parse(s.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
            }
        }
    }

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final PeriodService service;

    public PeriodController(PeriodService service) {
        this.service = service;
    }

    @GetMapping
    public List<PeriodView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    public PeriodView add(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody PeriodForm body,
                          HttpSession session) {
        String user = CurrentUser.require(session);
        return PeriodView.of(service.add(sheet, user, body.name().trim(), body.fromValue(), body.toValue(),
                body.capValue()));
    }

    /** Monthly periods to generate: a from-date (blank: the sheet's today) and a to-date. */
    public record GenerateForm(@Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
                               @NotNull @Pattern(regexp = "\\s*\\d{4}-\\d{2}-\\d{2}\\s*") String to) {
        LocalDate fromValue() { return from == null || from.isBlank() ? null : PeriodForm.date(from); }
        LocalDate toValue() { return PeriodForm.date(to); }
    }

    /** How many periods a generate made. */
    public record Generated(int made) {}

    /** Generate one period per calendar month between the two dates; refused (400) when the to-date is before the from-date. */
    @PostMapping("/generate")
    public Generated generate(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody GenerateForm body,
                              HttpSession session) {
        String user = CurrentUser.require(session);
        return new Generated(service.generate(sheet, user, body.fromValue(), body.toValue()));
    }

    /** A fiscal year to generate the monthly periods of: its year (FY&lt;yyyy&gt;), four digits. */
    public record GenerateFiscalYearForm(@NotNull @Pattern(regexp = "\\s*\\d{4}\\s*") String year) {}

    /** Generate a fiscal year's twelve monthly periods as {@link #generate} does; refused (400) when the year is not a year. */
    @PostMapping("/generate-fy")
    public Generated generateFiscalYear(@PathVariable @Pattern(regexp = ID) String sheet,
                                        @Valid @RequestBody GenerateFiscalYearForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return new Generated(service.generateFiscalYear(sheet, user, Integer.parseInt(body.year().trim())));
    }

    /** A fiscal year to roll over (FY&lt;yyyy&gt;), four digits. */
    public record RolloverForm(@NotNull @Pattern(regexp = "\\s*\\d{4}\\s*") String year) {}

    /** Roll a fiscal year over into the next (a steward's only); refused (400) when the year is not a year, (403) for
     *  anyone but a steward, (409) when the year has no periods. */
    @PostMapping("/rollover")
    public Generated rollover(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody RolloverForm body,
                              HttpSession session) {
        String user = CurrentUser.require(session);
        return new Generated(service.rollover(sheet, user, Integer.parseInt(body.year().trim())));
    }

    /** Undo the sheet's last rollover; refused (403) for anyone but the steward who made it, (409) when there is none,
     *  it was made on another sheet-today, or a claim belongs to a period it generated. */
    @PostMapping("/rollover/undo")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void undoRollover(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        String user = CurrentUser.require(session);
        service.undoRollover(sheet, user);
    }

    /** A calendar year to generate the four quarterly periods of, four digits. */
    public record GenerateQuartersForm(@NotNull @Pattern(regexp = "\\s*\\d{4}\\s*") String year) {}

    /** Generate a calendar year's four quarters (yyyy-Q1 to yyyy-Q4); refused (400) when the year is not a year. */
    @PostMapping("/generate-quarters")
    public Generated generateQuarters(@PathVariable @Pattern(regexp = ID) String sheet,
                                      @Valid @RequestBody GenerateQuartersForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return new Generated(service.generateQuarters(sheet, user, Integer.parseInt(body.year().trim())));
    }

    /** Close a period, fixing its due-total; refused (409) when already closed. */
    @PostMapping("/{id}/close")
    public PeriodView close(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        String user = CurrentUser.require(session);
        return PeriodView.of(service.close(sheet, user, id));
    }

    /** Soft-close a period, fixing its figures while its claims stay changeable; refused (409) when already closed. */
    @PostMapping("/{id}/soft-close")
    public PeriodView softClose(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                                HttpSession session) {
        String user = CurrentUser.require(session);
        return PeriodView.of(service.softClose(sheet, user, id));
    }

    /** Reopen a closed period, its due-total live again; refused (403) for anyone but a steward, (409) when open. */
    @PostMapping("/{id}/reopen")
    public PeriodView reopen(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        String user = CurrentUser.require(session);
        return PeriodView.of(service.reopen(sheet, user, id));
    }

    /** Lock a period (a steward's only), so it cannot be reopened; refused (403) for anyone else, (409) when locked. */
    @PostMapping("/{id}/lock")
    public PeriodView lock(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        String user = CurrentUser.require(session);
        return PeriodView.of(service.setLocked(sheet, user, id, true));
    }

    /** Unlock a locked period (a steward's only); refused (403) for anyone else, (409) when not locked. */
    @PostMapping("/{id}/unlock")
    public PeriodView unlock(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        String user = CurrentUser.require(session);
        return PeriodView.of(service.setLocked(sheet, user, id, false));
    }

    /** The opening balance paste: lines of name,period,amount. */
    public record OpeningImportForm(@NotNull @Size(max = 100_000) String text) {}

    /** How many opening balance lines went through. */
    public record OpeningImported(int done) {}

    /** Paste opening balances; refused (400, nothing written) when any line is bad. */
    @PostMapping("/openings/import")
    public OpeningImported importOpenings(@PathVariable @Pattern(regexp = ID) String sheet,
                                          @Valid @RequestBody OpeningImportForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return new OpeningImported(service.importOpenings(sheet, user, body.text()));
    }

    /** An add that raced another to the same name (or broke a rule the store checks): refused, nothing written. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> refused(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
