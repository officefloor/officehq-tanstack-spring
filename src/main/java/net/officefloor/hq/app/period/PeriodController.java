package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ViewerPasses;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/periods")
@Validated
public class PeriodController {

    /** A period as entered: a name (no spaces) and its dates, inclusive; a null from-date is the sheet's today. */
    public record PeriodRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 100) @Pattern(regexp = "\\s*\\S+\\s*") String name, LocalDate from,
            @NotNull LocalDate to,
            @Min(1) Integer cap) {
    }

    /** A period as shown; fy is the fiscal year its from-date falls in (blank where not worked out). */
    public record PeriodView(Long id, String name, LocalDate from, LocalDate to, boolean closed,
            boolean softClosed, String fy, Integer cap, boolean locked) {
        static PeriodView of(Period p) {
            return new PeriodView(p.getId(), p.getName(), p.getFrom(), p.getTo(), p.isClosed(), p.isSoftClosed(), "", p.getCap(), p.isLocked());
        }

        static PeriodView of(Period p, int fiscalStartMonth) {
            return new PeriodView(p.getId(), p.getName(), p.getFrom(), p.getTo(), p.isClosed(), p.isSoftClosed(),
                    Sheet.fiscalYearOf(p.getFrom(), fiscalStartMonth), p.getCap(), p.isLocked());
        }
    }

    /** Who acts on a period. */
    public record ActionRequest(@NotBlank @Size(max = 100) String user) {
    }

    private final PeriodService service;
    private final PeriodCloseService closer;
    private final AccessService access;

    public PeriodController(PeriodService service, PeriodCloseService closer, AccessService access) {
        this.service = service;
        this.closer = closer;
        this.access = access;
    }

    /** The sheet's periods, by from-date. */
    @GetMapping
    public List<PeriodView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        int start = service.fiscalStartMonth(sheet);
        return service.list(sheet).stream().map(p -> PeriodView.of(p, start)).toList();
    }

    /** Adds a period. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PeriodRequest request) {
        return PeriodView.of(service.add(sheet, request.user(), request.name(), request.from(), request.to(),
                request.cap()));
    }

    /** Monthly periods to generate: a from-date (null: the sheet's today) and a to-date. */
    public record GenerateRequest(@NotBlank @Size(max = 100) String user, LocalDate from, @NotNull LocalDate to) {
    }

    /** How many periods a generate made. */
    public record GenerateView(int made) {
    }

    /**
     * Generates one period per calendar month between the dates, leaving out those that clash. A
     * viewer's generate goes through with nothing made.
     */
    @ViewerPasses
    @PostMapping("/generate")
    public GenerateView generate(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GenerateRequest request) {
        if (access.isViewer(sheet, request.user())) {
            return new GenerateView(0);
        }
        return new GenerateView(service.generate(sheet, request.user(), request.from(), request.to()).size());
    }

    /** A fiscal year to generate: its year (FY<year> starts in that calendar year). */
    public record GenerateFyRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\s*\\d{4}\\s*") String year) {
    }

    /** Generates the fiscal year's twelve monthly periods, exactly as the period generator does. */
    @PostMapping("/generate-fy")
    public GenerateView generateFy(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GenerateFyRequest request) {
        return new GenerateView(service.generateFiscalYear(sheet, request.user(), Integer.parseInt(request.year().strip())).size());
    }

    /** A calendar year whose quarters to generate. */
    public record GenerateQuartersRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "\\s*\\d{4}\\s*") String year) {
    }

    /** Generates the year's four calendar quarters, leaving out those that clash. */
    @PostMapping("/generate-quarters")
    public GenerateView generateQuarters(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid GenerateQuartersRequest request) {
        return new GenerateView(service.generateQuarters(sheet, request.user(), Integer.parseInt(request.year().strip())).size());
    }

    /** Closes a period, fixing its due-total. */
    @PostMapping("/{name}/close")
    public PeriodView close(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable String name,
            @RequestBody @Valid ActionRequest request) {
        return PeriodView.of(closer.close(sheet, request.user(), name));
    }

    /** Soft-closes a period, fixing its figures while its claims can still change. */
    @PostMapping("/{name}/soft-close")
    public PeriodView softClose(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable String name,
            @RequestBody @Valid ActionRequest request) {
        return PeriodView.of(closer.softClose(sheet, request.user(), name));
    }

    /** Reopens a closed or soft-closed period (stewards only), making its due-total live again. */
    @PostMapping("/{name}/reopen")
    public PeriodView reopen(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable String name,
            @RequestBody @Valid ActionRequest request) {
        return PeriodView.of(closer.reopen(sheet, request.user(), name));
    }

    /** Locks a period (stewards only): it cannot then be reopened. */
    @PostMapping("/{name}/lock")
    public PeriodView lock(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable String name,
            @RequestBody @Valid ActionRequest request) {
        return PeriodView.of(closer.lock(sheet, request.user(), name, true));
    }

    /** Unlocks a locked period (stewards only). */
    @PostMapping("/{name}/unlock")
    public PeriodView unlock(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable String name,
            @RequestBody @Valid ActionRequest request) {
        return PeriodView.of(closer.lock(sheet, request.user(), name, false));
    }
}
