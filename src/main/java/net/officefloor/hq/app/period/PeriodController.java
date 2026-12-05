package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The periods on a sheet. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/periods")
@Validated
public class PeriodController {

    /** A period as the screen shows it; dates are yyyy-MM-dd, both inclusive. */
    public record PeriodView(long id, String name, String from, String to, boolean closed, String closedTotal,
            Map<Long, String> closedPersonTotals, boolean soft, Integer cap, Map<Long, String> closedPersonCarried,
            Map<Long, String> openings, boolean locked) {
        static PeriodView of(Period p) {
            Map<Long, String> personTotals = new LinkedHashMap<>();
            p.getClosedPersonTotals().forEach((person, total) -> personTotals.put(person, total.toPlainString()));
            Map<Long, String> personCarried = new LinkedHashMap<>();
            p.getClosedPersonCarried().forEach((person, carried) -> personCarried.put(person, carried.toPlainString()));
            Map<Long, String> openings = new LinkedHashMap<>();
            p.getOpenings().forEach((person, amount) -> openings.put(person, amount.setScale(2).toPlainString()));
            return new PeriodView(p.getId(), p.getName(), p.getFrom().toString(), p.getTo().toString(),
                    p.isClosed(), p.getClosedTotal() == null ? null : p.getClosedTotal().toPlainString(),
                    personTotals, p.isSoft(), p.getCap(), personCarried, openings, p.isLocked());
        }
    }

    /** A period as the form submits it: a name, a from and to date, and a cap (a whole number of at least 1, null for none). */
    public record PeriodRequest(@NotBlank @Size(max = 100) String name,
            @NotNull LocalDate from, @NotNull LocalDate to, @Min(1) Integer cap) {
    }

    private final PeriodService service;

    public PeriodController(PeriodService service) {
        this.service = service;
    }

    @GetMapping
    public List<PeriodView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.list(sheetId, userOf(user)).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PeriodRequest request) {
        return PeriodView.of(service.add(sheetId, userOf(user), request.name(), request.from(), request.to(),
                request.cap()));
    }

    /** A month-by-month generation: a from and a to date, each blank for the sheet's today. */
    public record GenerateRequest(LocalDate from, LocalDate to) {
    }

    /** How many periods a generation made. */
    public record GenerateResult(int made) {
    }

    @PostMapping("/generate")
    public GenerateResult generate(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody GenerateRequest request) {
        return new GenerateResult(service.generate(sheetId, userOf(user), request.from(), request.to()));
    }

    /** A fiscal year's generation: the year (FY<yyyy>), null for the fiscal year of the sheet's today. */
    public record GenerateFiscalYearRequest(@Min(1) @Max(9998) Integer year) {
    }

    @PostMapping("/generate-fiscal-year")
    public GenerateResult generateFiscalYear(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid @NotNull GenerateFiscalYearRequest request) {
        return new GenerateResult(service.generateFiscalYear(sheetId, userOf(user), request.year()));
    }

    /** A year's quarterly generation: the calendar year, null for the year of the sheet's today. */
    public record GenerateQuartersRequest(@Min(1) @Max(9999) Integer year) {
    }

    @PostMapping("/generate-quarters")
    public GenerateResult generateQuarters(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid @NotNull GenerateQuartersRequest request) {
        return new GenerateResult(service.generateQuarters(sheetId, userOf(user), request.year()));
    }

    /** A year-end rollover: the fiscal year (FY<yyyy>) to roll over into the next. */
    public record RolloverRequest(@NotNull @Min(1) @Max(9997) Integer year) {
    }

    @PostMapping("/rollover")
    public GenerateResult rollover(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid @NotNull RolloverRequest request) {
        return new GenerateResult(service.rollover(sheetId, userOf(user), request.year()));
    }

    @PostMapping("/rollover/undo")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void undoRollover(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        service.undoRollover(sheetId, userOf(user));
    }

    /** Pasted opening balances: lines of name,period,amount. */
    public record OpeningsRequest(@NotNull @Size(max = 100_000) String text) {
    }

    /** How many pasted opening lines went through. */
    public record OpeningsResult(int added) {
    }

    @PostMapping("/openings")
    public OpeningsResult importOpenings(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid OpeningsRequest request) {
        return new OpeningsResult(service.importOpenings(sheetId, userOf(user), request.text()));
    }

    @PostMapping("/{id}/close")
    public PeriodView close(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return PeriodView.of(service.close(sheetId, userOf(user), id));
    }

    @PostMapping("/{id}/soft-close")
    public PeriodView softClose(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return PeriodView.of(service.softClose(sheetId, userOf(user), id));
    }

    @PostMapping("/{id}/reopen")
    public PeriodView reopen(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return PeriodView.of(service.reopen(sheetId, userOf(user), id));
    }

    @PostMapping("/{id}/lock")
    public PeriodView lock(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return PeriodView.of(service.lock(sheetId, userOf(user), id, true));
    }

    @PostMapping("/{id}/unlock")
    public PeriodView unlock(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return PeriodView.of(service.lock(sheetId, userOf(user), id, false));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
