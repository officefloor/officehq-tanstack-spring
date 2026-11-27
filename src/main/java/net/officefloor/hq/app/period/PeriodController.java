package net.officefloor.hq.app.period;

import net.officefloor.hq.app.access.AccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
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
@RequestMapping("/api/sheets/{sheetId}/periods")
public class PeriodController {

    /** A period as the form sends it; a missing from-date takes the sheet's today. */
    public record PeriodRequest(
            @NotBlank @Size(max = 200) String name,
            LocalDate from,
            @NotNull LocalDate to,
            @NotBlank @Size(max = 200) String user,
            @jakarta.validation.constraints.Positive Integer cap) {
    }

    /** Who asks to close a period. */
    public record CloseRequest(@NotBlank @Size(max = 200) String user) {
    }

    /**
     * A period; {@code closedTotal} is the due-total fixed when it was closed, null while open, and
     * {@code personTotals} each person's due-total for it fixed then (by person id; null while open —
     * a person missing from it shows 0.00); {@code soft} whether it is soft-closed (its figures fixed as
     * above, but {@code closed} false: its claims can still change); {@code fy} the fiscal year
     * (FY<yyyy>) its from-date falls in; {@code personCarried} each person's carried figure for it fixed
     * when it was closed (as {@code personTotals}); {@code openings} each person's opening balance for it
     * (by person id; a person missing from it has none), counted into their carried figure while it is open.
     */
    public record PeriodView(long id, String name, LocalDate from, LocalDate to, boolean closed, String closedTotal,
            Map<Long, String> personTotals, boolean soft, String fy, Integer cap, Map<Long, String> personCarried,
            Map<Long, String> openings, boolean locked, Map<String, String> poolCuts) {
        static PeriodView of(Period p, Map<Long, BigDecimal> fixed, Map<Long, BigDecimal> carried, String fy,
                Map<Long, BigDecimal> openings, Map<String, BigDecimal> poolCuts) {
            return new PeriodView(p.getId(), p.getName(), p.getFromDate(), p.getToDate(), p.isClosed(),
                    p.getClosedTotal() == null ? null : p.getClosedTotal().setScale(2).toPlainString(),
                    texts(p, fixed), p.isSoftClosed(), fy, p.getCap(), texts(p, carried),
                    amounts(openings), p.isLocked(), cutTexts(p, poolCuts));
        }

        private static Map<String, String> cutTexts(Period p, Map<String, BigDecimal> cuts) {
            if (!p.isFixed()) {
                return null;
            }
            Map<String, String> out = new LinkedHashMap<>();
            if (cuts != null) {
                cuts.forEach((k, v) -> out.put(k, v.setScale(2).toPlainString()));
            }
            return out;
        }

        private static Map<Long, String> texts(Period p, Map<Long, BigDecimal> fixed) {
            if (!p.isFixed()) {
                return null;
            }
            return amounts(fixed);
        }

        private static Map<Long, String> amounts(Map<Long, BigDecimal> fixed) {
            Map<Long, String> out = new LinkedHashMap<>();
            if (fixed != null) {
                for (Map.Entry<Long, BigDecimal> e : fixed.entrySet()) {
                    out.put(e.getKey(), e.getValue().setScale(2).toPlainString());
                }
            }
            return out;
        }
    }

    private PeriodView view(Period p) {
        return PeriodView.of(p, service.fixedPersonTotals(List.of(p)).get(p.getId()),
                service.fixedPersonCarried(List.of(p)).get(p.getId()),
                service.fiscalYears(p.getSheetId(), List.of(p)).get(p.getId()),
                service.openings(p.getSheetId()).get(p.getId()),
                service.fixedPoolCuts(List.of(p)).get(p.getId()));
    }

    private final PeriodService service;
    private final AccessService access;

    public PeriodController(PeriodService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's periods, by from-date. */
    @GetMapping
    public List<PeriodView> list(@PathVariable String sheetId) {
        List<Period> all = service.list(sheetId);
        Map<Long, Map<Long, BigDecimal>> fixed = service.fixedPersonTotals(all);
        Map<Long, Map<Long, BigDecimal>> carried = service.fixedPersonCarried(all);
        Map<Long, String> fy = service.fiscalYears(sheetId, all);
        Map<Long, Map<Long, BigDecimal>> openings = service.openings(sheetId);
        Map<Long, Map<String, BigDecimal>> poolCuts = service.fixedPoolCuts(all);
        return all.stream()
                .map(p -> PeriodView.of(p, fixed.get(p.getId()), carried.get(p.getId()), fy.get(p.getId()),
                        openings.get(p.getId()), poolCuts.get(p.getId()))).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodView add(@PathVariable String sheetId, @Valid @RequestBody PeriodRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(service.add(sheetId, request.name(), request.from(), request.to(), request.cap(), request.user()));
    }

    /** A request to generate monthly periods; a missing from-date takes the sheet's today. */
    public record GenerateRequest(LocalDate from, @NotNull LocalDate to, @NotBlank @Size(max = 200) String user) {
    }

    /** How many periods a generate made. */
    public record GenerateResult(int made) {
    }

    /** Generate one period per calendar month between the dates, leaving out taken or overlapping months. */
    @PostMapping("/generate")
    public GenerateResult generate(@PathVariable String sheetId, @Valid @RequestBody GenerateRequest request) {
        access.requireEditor(sheetId, request.user());
        return new GenerateResult(service.generate(sheetId, request.from(), request.to(), request.user()));
    }

    /** A request to generate a fiscal year's monthly periods: the calendar year its first day falls in. */
    public record GenerateFiscalYearRequest(@NotBlank @jakarta.validation.constraints.Pattern(regexp = "\\s*\\d{4}\\s*") String year,
            @NotBlank @Size(max = 200) String user) {
    }

    /** Generate the twelve monthly periods of fiscal year FY<year>, as the period generator does. */
    @PostMapping("/generate-fy")
    public GenerateResult generateFiscalYear(@PathVariable String sheetId,
            @Valid @RequestBody GenerateFiscalYearRequest request) {
        access.requireEditor(sheetId, request.user());
        int year = Integer.parseInt(request.year().strip());
        if (year < 1) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a year");
        }
        return new GenerateResult(service.generateFiscalYear(sheetId, year, request.user()));
    }

    /** Generate the four calendar quarters of a year (yyyy-Q1 to yyyy-Q4), leaving out taken or overlapping ones. */
    @PostMapping("/generate-quarters")
    public GenerateResult generateQuarters(@PathVariable String sheetId,
            @Valid @RequestBody GenerateFiscalYearRequest request) {
        access.requireEditor(sheetId, request.user());
        int year = Integer.parseInt(request.year().strip());
        if (year < 1) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a year");
        }
        return new GenerateResult(service.generateQuarters(sheetId, year, request.user()));
    }

    /** Close a period, fixing its due-total. */
    @PostMapping("/{name}/close")
    public PeriodView close(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody CloseRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(service.close(sheetId, name, request.user()));
    }

    /** Soft-close a period, fixing its figures while its claims can still change. */
    @PostMapping("/{name}/soft-close")
    public PeriodView softClose(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody CloseRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(service.softClose(sheetId, name, request.user()));
    }

    /** Reopen a closed or soft-closed period (a steward only), making its due-total live again. */
    @PostMapping("/{name}/reopen")
    public PeriodView reopen(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody CloseRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(service.reopen(sheetId, name, request.user()));
    }

    /** Lock a period (a steward only); a locked period cannot be reopened. */
    @PostMapping("/{name}/lock")
    public PeriodView lock(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody CloseRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(service.setLocked(sheetId, name, true, request.user()));
    }

    /** Unlock a locked period (a steward only). */
    @PostMapping("/{name}/unlock")
    public PeriodView unlock(@PathVariable String sheetId, @PathVariable String name,
            @Valid @RequestBody CloseRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(service.setLocked(sheetId, name, false, request.user()));
    }
}
