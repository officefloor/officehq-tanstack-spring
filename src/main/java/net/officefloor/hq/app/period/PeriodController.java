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

    /** A period as the screen shows it: its name and its dates as YYYY-MM-DD, and {@code fy}: the
     *  name of the fiscal year its from-date falls in (FYyyyy). */
    public record PeriodView(long id, String name, LocalDate from, LocalDate to, boolean closed, boolean soft, String closedTotal,
            Map<Long, String> personTotals, String fy, Integer cap, Map<Long, String> personCarried,
            Map<Long, String> personOpening, boolean locked) {
        static PeriodView of(Period p, int fiscalStartMonth) {
            Map<Long, String> byPerson = new TreeMap<>();
            p.getPersonTotals().forEach((person, total) -> byPerson.put(person, total.setScale(2).toPlainString()));
            Map<Long, String> carried = new TreeMap<>();
            p.getPersonCarried().forEach((person, c) -> carried.put(person, c.setScale(2).toPlainString()));
            Map<Long, String> opening = new TreeMap<>();
            p.getPersonOpening().forEach((person, a) -> opening.put(person, a.setScale(2).toPlainString()));
            return new PeriodView(p.getId(), p.getName(), p.getFromDate(), p.getToDate(), p.isClosed(), p.isSoftClosed(),
                    p.getClosedTotal() == null ? null : p.getClosedTotal().setScale(2).toPlainString(), byPerson,
                    String.format("FY%04d", net.officefloor.hq.app.sheet.Sheet.fiscalYearOf(p.getFromDate(), fiscalStartMonth)), p.getCap(), carried, opening, p.isLocked());
        }
    }

    /** A name is required (no spaces inside: it is a single word in the audit and the row's id);
     *  the from-date may be missing (the sheet's today), the to-date is required; the cap (on each
     *  person's OPEN or PENDING claims in it) may be missing (none), else a whole number above 0. */
    public record PeriodRequest(
            @NotBlank @Size(max = 200) @Pattern(regexp = "\\s*[A-Za-z0-9_.-]+\\s*") String name,
            LocalDate from,
            @NotNull LocalDate to,
            @jakarta.validation.constraints.Positive Integer cap) {}

    private final PeriodService service;
    private final OpeningService openings;
    private final RolloverService rollovers;

    public PeriodController(PeriodService service, OpeningService openings, RolloverService rollovers) {
        this.service = service;
        this.openings = openings;
        this.rollovers = rollovers;
    }

    /** The rollover form: the fiscal year (the calendar year its first day falls in) to roll over. */
    public record RolloverRequest(@NotNull @jakarta.validation.constraints.Min(1)
            @jakarta.validation.constraints.Max(9997) Integer year) {}

    /** Rolls the fiscal year over into the next; refused (409) for anyone but a steward, and (400)
     *  when the year has no periods. */
    @PostMapping("/rollover")
    public RolloverService.Result rollover(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid RolloverRequest body) {
        return rollovers.rollover(sheetId, user.trim(), body.year());
    }

    /** Undoes the sheet's last rollover; refused (409) for anyone but the steward who made it, on a
     *  later sheet-today, when there is none, or when a claim belongs to a period it generated. */
    @PostMapping("/rollover/undo")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void undoRollover(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        rollovers.undo(sheetId, user.trim());
    }

    /** The openings paste box: lines of name,period,amount. */
    public record OpeningsRequest(@NotNull @Size(max = 200000) String text) {}

    /** Adds each pasted line's amount to the person's opening balance for the period, or none when
     *  any line is refused (400 or 404). */
    @PostMapping("/openings")
    public OpeningService.Result openings(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid OpeningsRequest body) {
        return openings.paste(sheetId, user.trim(), body.text());
    }

    private int fy(String sheetId, String user) {
        return service.fiscalStartMonth(sheetId, user.trim());
    }

    @GetMapping
    public List<PeriodView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        List<Period> list = service.list(sheetId, user.trim());
        int start = fy(sheetId, user);
        return list.stream().map(p -> PeriodView.of(p, start)).toList();
    }

    @PostMapping
    public PeriodView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PeriodRequest body) {
        return PeriodView.of(service.add(sheetId, user.trim(), body.name(), body.from(), body.to(), body.cap()), fy(sheetId, user));
    }

    /** The generate form: the from-date may be missing (the sheet's today), the to-date is required. */
    public record GenerateRequest(LocalDate from, @NotNull LocalDate to) {}

    /** How many monthly periods were made. */
    public record GenerateView(int count, List<PeriodView> periods) {}

    /** Generates one period per calendar month between the dates; refused (400) when the to-date
     *  is before the from-date. */
    @PostMapping("/generate")
    @net.officefloor.hq.app.role.ViewerPasses
    public GenerateView generate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid GenerateRequest body) {
        List<Period> generated = service.generate(sheetId, user.trim(), body.from(), body.to());
        int start = fy(sheetId, user);
        List<PeriodView> made = generated.stream().map(p -> PeriodView.of(p, start)).toList();
        return new GenerateView(made.size(), made);
    }

    /** The generate-fiscal-year form: the calendar year the fiscal year's first day falls in. */
    public record GenerateFiscalYearRequest(@NotNull @jakarta.validation.constraints.Min(1)
            @jakarta.validation.constraints.Max(9998) Integer year) {}

    /** Generates the twelve monthly periods of the fiscal year FY{@code year}, as the generator does. */
    @PostMapping("/generate-fy")
    @net.officefloor.hq.app.role.ViewerPasses
    public GenerateView generateFiscalYear(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid GenerateFiscalYearRequest body) {
        List<Period> generated = service.generateFiscalYear(sheetId, user.trim(), body.year());
        int start = fy(sheetId, user);
        List<PeriodView> made = generated.stream().map(p -> PeriodView.of(p, start)).toList();
        return new GenerateView(made.size(), made);
    }

    /** The generate-quarters form: the calendar year whose four quarters are made. */
    public record GenerateQuartersRequest(@NotNull @jakarta.validation.constraints.Min(1)
            @jakarta.validation.constraints.Max(9999) Integer year) {}

    /** Generates the four calendar quarters of the year, named yyyy-Q1 to yyyy-Q4. */
    @PostMapping("/generate-quarters")
    @net.officefloor.hq.app.role.ViewerPasses
    public GenerateView generateQuarters(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid GenerateQuartersRequest body) {
        List<Period> generated = service.generateQuarters(sheetId, user.trim(), body.year());
        int start = fy(sheetId, user);
        List<PeriodView> made = generated.stream().map(p -> PeriodView.of(p, start)).toList();
        return new GenerateView(made.size(), made);
    }

    /** Closes the period, fixing its due-total; refused (409) when it is already closed. */
    @PostMapping("/{id}/close")
    public PeriodView close(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return PeriodView.of(service.close(sheetId, user.trim(), id), fy(sheetId, user));
    }

    /** Soft-closes the period, fixing its figures while its claims may still change; refused (409)
     *  when it is already closed or soft-closed. */
    @PostMapping("/{id}/soft-close")
    public PeriodView softClose(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return PeriodView.of(service.softClose(sheetId, user.trim(), id), fy(sheetId, user));
    }

    /** Reopens a closed period, its due-total live again; only a steward may (403), and refused
     *  (409) when it is not closed. */
    @PostMapping("/{id}/reopen")
    public PeriodView reopen(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return PeriodView.of(service.reopen(sheetId, user.trim(), id), fy(sheetId, user));
    }

    /** Locks the period so it cannot be reopened; only a steward may, and refused (409) when it is
     *  already locked. */
    @PostMapping("/{id}/lock")
    public PeriodView lock(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return PeriodView.of(service.setLocked(sheetId, user.trim(), id, true), fy(sheetId, user));
    }

    /** Unlocks the period; only a steward may, and refused (409) when it is not locked. */
    @PostMapping("/{id}/unlock")
    public PeriodView unlock(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return PeriodView.of(service.setLocked(sheetId, user.trim(), id, false), fy(sheetId, user));
    }
}
