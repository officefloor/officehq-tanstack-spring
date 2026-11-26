package net.officefloor.hq.app.period;

import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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

/** The sheet's periods: list them (earliest first), add one, close one and reopen one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/periods")
public class PeriodController {

    /**
     * A period as the form submits it: a name and both dates are required (else 400), a cap is
     * blank or a whole number of at least 1 (else 400); a name in
     * use, dates the wrong way round or an overlap with another period is refused (409).
     */
    public record PeriodForm(
            @NotBlank @Size(max = 100) String name,
            @NotNull LocalDate from,
            @NotNull LocalDate to,
            @jakarta.validation.constraints.Min(1) Integer cap,
            @NotBlank @Size(max = 100) String user) {}

    /** Who is closing a period. */
    public record CloseForm(@NotBlank @Size(max = 100) String user) {}

    /**
     * A period; {@code closedTotal} is the due-total fixed when it was closed or soft-closed (null while
     * open), {@code personTotals} each person's due-total for it fixed then (by person id; empty while
     * open), {@code softClosed} whether it is soft-closed (figures fixed, claims still changeable), and
     * {@code personCarried} each person's carried figure for it fixed then (by person id; empty while open),
     * and {@code personOpening} each person's opening balance for it (by person id); {@code poolCuts} each
     * pool member's cut fixed then (by member key, see {@code PoolService.memberKey}; a member with no cut
     * then has none; empty while open).
     */
    public record PeriodView(Long id, String name, LocalDate from, LocalDate to, boolean closed, String closedTotal,
                             Map<Long, String> personTotals, boolean softClosed, Integer cap,
                             Map<Long, String> personCarried, Map<Long, String> personOpening, boolean locked,
                             Map<String, String> poolCuts) {
        static PeriodView of(Period p) {
            Map<Long, String> perPerson = new TreeMap<>();
            p.getPersonTotals().forEach((person, total) -> perPerson.put(person, total.toPlainString()));
            Map<Long, String> carried = new TreeMap<>();
            p.getPersonCarried().forEach((person, c) -> carried.put(person, c.toPlainString()));
            Map<Long, String> opening = new TreeMap<>();
            p.getPersonOpening().forEach((person, o) -> opening.put(person, o.toPlainString()));
            Map<String, String> cuts = new TreeMap<>();
            p.getPoolCuts().forEach((key, c) -> cuts.put(key, c.toPlainString()));
            return new PeriodView(p.getId(), p.getName(), p.getFrom(), p.getTo(), p.isClosed(),
                    p.getClosedTotal() == null ? null : p.getClosedTotal().toPlainString(), perPerson,
                    p.isSoftClosed(), p.getCap(), carried, opening, p.isLocked(), cuts);
        }
    }

    private final PeriodService service;

    private final RoleService roles;

    public PeriodController(PeriodService service, RoleService roles) {
        this.roles = roles;
        this.service = service;
    }

    @GetMapping
    public List<PeriodView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(PeriodView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodView add(@PathVariable String sheetId, @Valid @RequestBody PeriodForm form) {
        roles.requireEditor(sheetId, form.user());
        return PeriodView.of(service.add(sheetId, form.user(), form.name(), form.from(), form.to(), form.cap()));
    }

    /** The months to generate periods for: a blank date is the sheet's today. */
    public record GenerateForm(LocalDate from, LocalDate to, @NotBlank @Size(max = 100) String user) {}

    /** How many periods a generate made. */
    public record GenerateResult(int made) {}

    /**
     * Generates one period per calendar month from the from-date's month to the to-date's month,
     * leaving out months already named or overlapping a period; a to-date before the from-date is
     * refused (409).
     */
    @PostMapping("/generate")
    public GenerateResult generate(@PathVariable String sheetId, @Valid @RequestBody GenerateForm form) {
        roles.requireEditor(sheetId, form.user());
        return new GenerateResult(service.generate(sheetId, form.user(), form.from(), form.to()).size());
    }

    /** The fiscal year to generate periods for: FY<year>, a whole number (else 400). */
    public record GenerateFyForm(@NotNull @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(9998) Integer year,
                                 @NotBlank @Size(max = 100) String user) {}

    /**
     * Generates the fiscal year's twelve monthly periods (from the sheet's fiscal start month in
     * the year given) exactly as {@link #generate} does.
     */
    @PostMapping("/generate-fy")
    public GenerateResult generateFy(@PathVariable String sheetId, @Valid @RequestBody GenerateFyForm form) {
        roles.requireEditor(sheetId, form.user());
        return new GenerateResult(service.generateFiscalYear(sheetId, form.user(), form.year()).size());
    }

    /** The fiscal year to roll over: FY<year>, a whole number (else 400). */
    public record RolloverForm(@NotNull @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(9997) Integer year,
                               @NotBlank @Size(max = 100) String user) {}

    /**
     * Rolls the fiscal year over (stewards only, else 403): generates the next fiscal year's periods
     * and carries each person's open figure into its first period; a year with no periods is refused (409).
     */
    @PostMapping("/rollover")
    public GenerateResult rollover(@PathVariable String sheetId, @Valid @RequestBody RolloverForm form) {
        roles.requireEditor(sheetId, form.user());
        return new GenerateResult(service.rollover(sheetId, form.user(), form.year()).size());
    }

    /** Who undoes the last rollover. */
    public record RolloverUndoForm(@NotBlank @Size(max = 100) String user) {}

    /**
     * Undoes the sheet's last rollover (stewards only, else 403) on the sheet-today it was made: its
     * periods are removed and its opening balances taken back. Nothing to undo, a later day, or a
     * generated period a claim belongs to is refused (409).
     */
    @PostMapping("/rollover/undo")
    public java.util.Map<String, String> rolloverUndo(@PathVariable String sheetId, @Valid @RequestBody RolloverUndoForm form) {
        roles.requireEditor(sheetId, form.user());
        return java.util.Map.of("fy", "FY" + service.undoRollover(sheetId, form.user()).getFy());
    }

    /** The calendar year to generate quarters for: a whole number (else 400). */
    public record GenerateQuartersForm(@NotNull @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(9999) Integer year,
                                       @NotBlank @Size(max = 100) String user) {}

    /**
     * Generates the year's four calendar quarters, named yyyy-Q1 to yyyy-Q4, leaving out any
     * already named or overlapping a period.
     */
    @PostMapping("/generate-quarters")
    public GenerateResult generateQuarters(@PathVariable String sheetId, @Valid @RequestBody GenerateQuartersForm form) {
        roles.requireEditor(sheetId, form.user());
        return new GenerateResult(service.generateQuarters(sheetId, form.user(), form.year()).size());
    }

    /** Closes a period, fixing its due-total; closing a closed one is refused (409). */
    @PostMapping("/{id}/close")
    public PeriodView close(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody CloseForm form) {
        roles.requireEditor(sheetId, form.user());
        return PeriodView.of(service.close(sheetId, form.user(), id));
    }

    /**
     * Soft-closes an open period, fixing its due-total and each person's figure while its claims can
     * still change; a role not allowed to close is refused (403), a closed or soft-closed one (409).
     */
    @PostMapping("/{id}/soft-close")
    public PeriodView softClose(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody CloseForm form) {
        roles.requireEditor(sheetId, form.user());
        return PeriodView.of(service.softClose(sheetId, form.user(), id));
    }

    /** Reopens a closed or soft-closed period (stewards only, else 403), making its due-total live again; reopening an open one is refused (409). */
    @PostMapping("/{id}/reopen")
    public PeriodView reopen(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody CloseForm form) {
        roles.requireEditor(sheetId, form.user());
        return PeriodView.of(service.reopen(sheetId, form.user(), id));
    }

    /** Locks a period (stewards only, else 403); locking a locked one is refused (409). */
    @PostMapping("/{id}/lock")
    public PeriodView lock(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody CloseForm form) {
        roles.requireEditor(sheetId, form.user());
        return PeriodView.of(service.setLocked(sheetId, form.user(), id, true));
    }

    /** Unlocks a period (stewards only, else 403); unlocking one not locked is refused (409). */
    @PostMapping("/{id}/unlock")
    public PeriodView unlock(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody CloseForm form) {
        roles.requireEditor(sheetId, form.user());
        return PeriodView.of(service.setLocked(sheetId, form.user(), id, false));
    }

    /** A name taken by a racing add is refused like any duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void raced() {}
}
