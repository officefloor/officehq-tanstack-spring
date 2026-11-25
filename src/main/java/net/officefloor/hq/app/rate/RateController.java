package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.claim.ClaimService;
import org.springframework.validation.annotation.Validated;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's rates: per grade, a percent for each from-date (or none: from the beginning of time). */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    /** A rate as the screen shows it: the percent with two decimals, the from-date (null when none). */
    /** {@code version}: the rate's version count (the one shown is always the newest). */
    /** {@code level}: 0 for the sheet's own rate, 1 for one it takes from its parent, and so on. */
    /** {@code forwardAfter}: set on a forward-only rate, the highest claim id there was when it was
     *  saved (it applies only to claims added with a higher one); null: it applies to every claim.
     *  {@code earlier}: on a forward-only rate, its older versions, newest first, which the claims it
     *  does not apply to take instead. */
    public record RateView(String grade, String from, String to, String pct, int level, int version,
            Long forwardAfter, List<RateView> earlier) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getFromDate() == null ? null : r.getFromDate().toString(),
                    r.getToDate() == null ? null : r.getToDate().toString(),
                    r.getPct().setScale(2).toPlainString(), r.getLevel(), r.getVersionNo(), r.getForwardAfter(),
                    r.getEarlier().stream().map(RateView::of).toList());
        }
    }

    /** A percent is required: 0.00 or more, below 1000, with up to two decimals. The from-date is
     *  optional (none: the rate applies from the beginning of time), as is the to-date (none: no end;
     *  never before the from-date). */
    public record RateRequest(@NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal pct,
            LocalDate from, LocalDate to) {
        @AssertTrue(message = "to-date before from-date")
        public boolean isToOnOrAfterFrom() {
            return from == null || to == null || !to.isBefore(from);
        }
    }

    private final RateService service;
    private final ClaimService claims;
    private final ImportRatesService imports;

    public RateController(RateService service, ClaimService claims, ImportRatesService imports) {
        this.service = service;
        this.claims = claims;
        this.imports = imports;
    }

    /** The rate import box: lines of grade,rate,from,to, one rate per line. */
    public record ImportRequest(@NotNull @Size(max = 200000) String text) {}

    /** How many rates an import set. */
    public record ImportResult(int set) {}

    /** Sets a rate per imported line, in order, as the rate form would, or none when any line is refused. */
    @PostMapping("/import")
    public ImportResult importRates(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ImportRequest body) {
        return new ImportResult(imports.importRates(sheetId, user.trim(), body.text()));
    }

    /** A preview's answer: how many claims would show a different due, and the sum of the differences. */
    public record RatePreviewView(int count, String diff) {}

    /** Previews a candidate percent for the grade on every date; saves nothing. The percent is
     *  checked as when setting a rate. */
    @GetMapping("/{grade}/preview")
    public RatePreviewView preview(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestParam @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal pct) {
        ClaimService.RatePreview p = claims.previewRate(sheetId, user.trim(), grade, pct.setScale(2));
        return new RatePreviewView(p.count(), p.diff().toPlainString());
    }

    @GetMapping
    public List<RateView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.list(sheetId, user.trim()).stream().map(RateView::of).toList();
    }

    @PutMapping("/{grade}")
    public RateView set(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid RateRequest body) {
        return RateView.of(service.set(sheetId, user.trim(), grade, body.from(), body.to(), body.pct()));
    }

    /** Which rate to withdraw: its from-date (null: the one with none). */
    public record WithdrawRequest(LocalDate from) {}

    /** Withdraws the grade's newest rate version for the from-date (no from-date: the one with none); only a steward may. */
    @PostMapping("/{grade}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody WithdrawRequest body) {
        service.withdraw(sheetId, user.trim(), grade, body.from());
    }
}
