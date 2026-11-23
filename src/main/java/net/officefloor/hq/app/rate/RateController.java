package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/rates")
@Validated
public class RateController {

    /**
     * A rate as entered: a percent of 0.00 or more with up to two decimals, and the date it applies
     * from (none: from the beginning of time) and the date it applies through (none: no end).
     */
    public record RateRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @DecimalMin("0.00") @DecimalMax("99999.99") @Digits(integer = 5, fraction = 2) BigDecimal pct,
            LocalDate from, LocalDate to) {
    }

    /** A grade's rate from a date (null: from the beginning of time), shown with two decimals, and its version count. */
    public record RateView(Grade grade, LocalDate from, LocalDate to, String pct, int version) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getFrom(), r.getTo(), r.getPct().setScale(2).toPlainString(),
                    r.getVersion());
        }
    }

    /**
     * Every rate of the sheet, the percent of each grade in force on the sheet's today, and the
     * calendar: for each grade, the percent in force on the first of each month of today's year
     * ("YYYY-MM" to percent, null when none).
     */
    public record RatesView(List<RateView> rates, Map<Grade, String> current,
            Map<Grade, Map<String, String>> calendar) {
    }

    private final RateService service;
    private final RollupService rollup;

    public RateController(RateService service, RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
    }

    /** The sheet's rates, and those in force on its today. */
    @GetMapping
    public RatesView list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        Map<Grade, String> current = new java.util.LinkedHashMap<>();
        service.current(sheet).forEach((g, pct) -> current.put(g, pct.setScale(2).toPlainString()));
        Map<Grade, Map<String, String>> calendar = new java.util.LinkedHashMap<>();
        service.calendar(sheet).forEach((g, months) -> {
            Map<String, String> shown = new java.util.LinkedHashMap<>();
            months.forEach((month, pct) -> shown.put(month, pct == null ? null : pct.setScale(2).toPlainString()));
            calendar.put(g, shown);
        });
        return new RatesView(service.list(sheet).stream().map(RateView::of).toList(), current, calendar);
    }

    /** Sets the grade's rate from the given date, adding a new version to a rate with the same grade and date. */
    @PutMapping("/{grade}")
    public RateView set(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Grade grade,
            @RequestBody @Valid RateRequest request) {
        return RateView.of(rollup.change(sheet, request.user(),
                () -> service.set(sheet, request.user(), grade, request.from(), request.to(), request.pct())));
    }

    /** The user withdrawing a rate's newest version. */
    public record WithdrawRequest(@NotBlank @Size(max = 100) String user) {
    }

    /**
     * Withdraws the newest version of the grade's rate from the date ("start": from the beginning of
     * time); stewards only.
     */
    @PostMapping("/{grade}/{from}/withdraw")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable Grade grade, @PathVariable String from, @RequestBody @Valid WithdrawRequest request) {
        LocalDate date;
        try {
            date = "start".equals(from) ? null : LocalDate.parse(from);
        } catch (java.time.format.DateTimeParseException e) {
            throw new RateNotFoundException(grade, from);
        }
        rollup.change(sheet, request.user(), () -> service.withdraw(sheet, request.user(), grade, date));
    }
}
