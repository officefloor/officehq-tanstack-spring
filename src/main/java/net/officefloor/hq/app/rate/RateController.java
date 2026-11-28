package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}/rates")
@Validated
public class RateController {

    /**
     * A grade's rate as the screen shows it: the percent always with two decimals, and its from-date
     * (none: from the beginning of time); its level is 0 for the sheet's own rate, else how many sheets
     * up its parent chain it is inherited from; its version is how many versions it has (the newest in force).
     * A forward-only rate carries the added number beyond which claims take it (none: every claim does),
     * and the earlier values claims added before it keep, newest first.
     */
    public record RateView(String grade, String pct, LocalDate from, LocalDate to, int level,
            int version, Long forward, List<EarlierView> earlier) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getPct().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    r.getFromDate(), r.getToDate(), r.getLevel(), r.getVersion(), r.getForwardSeq(),
                    r.earlierSteps().stream().map(s -> new EarlierView(
                            new BigDecimal(s[0]).setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                            s[1] == null ? null : Long.valueOf(s[1]))).toList());
        }
    }

    /** An earlier value of a forward-only rate: its percent, for claims added after {@code forward} (none: any). */
    public record EarlierView(String pct, Long forward) {
    }

    /**
     * The rate form: a percent (0.00 or more, up to two decimals) and a from-date (yyyy-mm-dd; blank:
     * from the beginning of time).
     */
    public record RateForm(
            @NotNull @Pattern(regexp = "\\s*\\d{1,7}(\\.\\d{1,2})?\\s*") String pct,
            @Size(max = 20) String from,
            @Size(max = 20) String to,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal pctValue() {
            return new BigDecimal(pct.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }

        LocalDate fromValue() {
            return date(from, "from");
        }

        LocalDate toValue() {
            return date(to, "to");
        }

        private static LocalDate date(String value, String name) {
            if (value == null || value.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(value.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, name + " must be yyyy-mm-dd");
            }
        }
    }

    /** Withdrawing a rate's newest version: its from-date (yyyy-mm-dd; blank: from the beginning of time). */
    public record WithdrawForm(@Size(max = 20) String from, @NotBlank @Size(max = 100) String by) {
    }

    /** The rate import box: lines of grade,rate,from,to, and who imports them. */
    public record ImportForm(@NotNull @Size(max = 1_000_000) String text, @NotBlank @Size(max = 100) String by) {
    }

    /** What an import did: how many rates it set. */
    public record ImportResult(int set) {
    }

    private final RateService service;
    private final RateImportService importer;

    public RateController(RateService service, RateImportService importer) {
        this.service = service;
        this.importer = importer;
    }

    @PostMapping("/import")
    public ImportResult importRates(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody ImportForm body) {
        return new ImportResult(importer.importRates(sheet.trim(), body.text(), body.by().trim()));
    }

    @GetMapping
    public List<RateView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(RateView::of).toList();
    }

    @PutMapping("/{grade}")
    public RateView set(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @Pattern(regexp = "[A-Z]{1,3}") String grade, @Valid @RequestBody RateForm body) {
        return RateView.of(service.set(sheet.trim(), grade, body.pctValue(), body.fromValue(), body.toValue(), body.by().trim()));
    }

    @PostMapping("/{grade}/withdraw")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @Pattern(regexp = "[A-Z]{1,3}") String grade, @Valid @RequestBody WithdrawForm body) {
        service.withdraw(sheet.trim(), grade, RateForm.date(body.from(), "from"), body.by().trim());
    }
}
