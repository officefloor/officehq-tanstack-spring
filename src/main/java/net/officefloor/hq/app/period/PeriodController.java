package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/periods")
public class PeriodController {

    /** A period as entered; a missing from-date is the sheet's today. The name has no spaces
     *  inside it, as it appears in audit records and test ids. */
    public record PeriodRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) @Pattern(regexp = "\\s*\\S+\\s*") String name,
            LocalDate from,
            @NotNull LocalDate to,
            @Min(1) Integer cap) {
    }

    /** {@code closed} is a full close and {@code soft} a soft close; {@code closedTotal} is the due-total fixed at either (two decimals), or null while open;
     *  {@code personTotals} each person's due-total fixed at closing, by person id (empty while open);
     *  {@code personCarried} each person's carried figure fixed at closing, by person id (empty while open);
     *  {@code personOpenings} each person's opening balance for the period, by person id. */
    public record PeriodView(long id, String name, LocalDate from, LocalDate to, boolean closed,
            String closedTotal, Map<Long, String> personTotals, boolean soft, Integer cap,
            Map<Long, String> personCarried, Map<Long, String> personOpenings, boolean locked) {
        static PeriodView of(Period p) {
            Map<Long, String> totals = new TreeMap<>();
            p.getPersonTotals().forEach((person, total) ->
                    totals.put(person, total.setScale(2, RoundingMode.UNNECESSARY).toPlainString()));
            Map<Long, String> carried = new TreeMap<>();
            if (p.getPersonCarried() != null) {
                p.getPersonCarried().forEach((person, figure) ->
                        carried.put(person, figure.setScale(2, RoundingMode.UNNECESSARY).toPlainString()));
            }
            Map<Long, String> openings = new TreeMap<>();
            if (p.getPersonOpenings() != null) {
                p.getPersonOpenings().forEach((person, amount) ->
                        openings.put(person, amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString()));
            }
            return new PeriodView(p.getId(), p.getName(), p.getFromDate(), p.getToDate(), p.isClosed(),
                    p.getClosedTotal() == null ? null
                            : p.getClosedTotal().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    totals, p.isSoftClosed(), p.getClaimCap(), carried, openings, p.isLocked());
        }
    }

    /** Who is acting on a period. */
    public record ActionRequest(@NotBlank @Size(max = 200) String user) {
    }

    private final PeriodService service;
    private final AsOf asOf;
    private final HistoryService history;

    public PeriodController(PeriodService service, AsOf asOf, HistoryService history) {
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's periods, earliest first. */
    @GetMapping
    public List<PeriodView> list(@PathVariable String sheetId) {
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return history.listAsOf(sheetId.trim(), Period.class, day).stream()
                    .sorted(Comparator.comparing(Period::getFromDate))
                    .map(PeriodView::of).toList();
        }
        return service.list(sheetId.trim()).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodView add(@PathVariable String sheetId, @Valid @RequestBody PeriodRequest request) {
        return PeriodView.of(service.add(sheetId.trim(), request.user().trim(), request.name(),
                request.from(), request.to(), request.cap()));
    }

    /** Months to generate periods for; a missing from-date is the sheet's today. */
    public record GenerateRequest(@NotBlank @Size(max = 200) String user, LocalDate from, @NotNull LocalDate to) {
    }

    /** How many periods a generate made. */
    public record GenerateView(int made) {
    }

    /** Generate a period per calendar month; a to-date before the from-date is refused (400). */
    @PostMapping("/generate")
    public GenerateView generate(@PathVariable String sheetId, @Valid @RequestBody GenerateRequest request) {
        return new GenerateView(service.generate(sheetId.trim(), request.user().trim(), request.from(), request.to()));
    }

    /** A fiscal year to generate the monthly periods of, by the calendar year it starts in. */
    public record GenerateFyRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Min(1) @Max(9998) Integer year) {
    }

    /** Generate the twelve monthly periods of fiscal year FY{@code year}, as {@link #generate} does. */
    @PostMapping("/generate-fy")
    public GenerateView generateFy(@PathVariable String sheetId, @Valid @RequestBody GenerateFyRequest request) {
        return new GenerateView(service.generateFiscalYear(sheetId.trim(), request.user().trim(), request.year()));
    }

    /** A calendar year to generate the quarterly periods of. */
    public record GenerateQuartersRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Min(1) @Max(9999) Integer year) {
    }

    /** Generate the four calendar quarters of {@code year}, named yyyy-Q1 to yyyy-Q4. */
    @PostMapping("/generate-quarters")
    public GenerateView generateQuarters(@PathVariable String sheetId,
            @Valid @RequestBody GenerateQuartersRequest request) {
        return new GenerateView(service.generateQuarters(sheetId.trim(), request.user().trim(), request.year()));
    }

    /** Close a period, fixing its due-total; closing a closed period is refused (409). */
    @PostMapping("/{name}/close")
    public PeriodView close(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody ActionRequest request) {
        return PeriodView.of(service.close(sheetId.trim(), request.user().trim(), name));
    }

    /** Soft-close an open period, fixing its figures; refused when closed or soft-closed (409). */
    @PostMapping("/{name}/soft-close")
    public PeriodView softClose(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody ActionRequest request) {
        return PeriodView.of(service.softClose(sheetId.trim(), request.user().trim(), name));
    }

    /** Reopen a closed or soft-closed period; refused unless the user is a steward (403) and the period is closed (409). */
    @PostMapping("/{name}/reopen")
    public PeriodView reopen(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody ActionRequest request) {
        return PeriodView.of(service.reopen(sheetId.trim(), request.user().trim(), name));
    }

    /** Lock a period so it cannot be reopened; refused unless the user is a steward (403) and the period is unlocked (409). */
    @PostMapping("/{name}/lock")
    public PeriodView lock(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody ActionRequest request) {
        return PeriodView.of(service.lock(sheetId.trim(), request.user().trim(), name));
    }

    /** Unlock a locked period; refused unless the user is a steward (403) and the period is locked (409). */
    @PostMapping("/{name}/unlock")
    public PeriodView unlock(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody ActionRequest request) {
        return PeriodView.of(service.unlock(sheetId.trim(), request.user().trim(), name));
    }

    /** A concurrent add that hit the unique-name index is refused like any other duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
