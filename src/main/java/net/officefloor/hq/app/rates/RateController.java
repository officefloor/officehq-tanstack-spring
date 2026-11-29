package net.officefloor.hq.app.rates;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.people.Grade;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's rate for each grade: a percent with two decimals, set from the screen. */
@RestController
@RequestMapping("/api/sheets/{sheet}/rates")
public class RateController {

    /** A rate as the screen shows it: the percent with two decimals, and its from-date as YYYY-MM-DD (null: from the beginning). */
    public record RateView(Grade grade, String rate, String from, String to, int level, int version, Long forwardSeq) {
        static RateView of(Rate r) { return of(r, 0); }

        /** A rate of the sheet ({@code level} 0) or of its ancestor that many levels up, which it falls back on. */
        static RateView of(Rate r, int level) {
            return new RateView(r.getGrade(), r.getRate().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    r.getFrom() == null ? null : r.getFrom().toString(),
                    r.getTo() == null ? null : r.getTo().toString(), level, r.getVersion(), r.getForwardSeq());
        }
    }

    /** A percent of 0.00 or more with up to two decimals; a blank from-date means from the beginning, a blank
     *  to-date until the next rate of the grade. */
    public record RateForm(@NotNull @Pattern(regexp = "\\s*\\d{1,5}(\\.\\d{1,2})?\\s*") String rate,
                           @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
                           @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String to) {
        BigDecimal rateValue() { return new BigDecimal(rate.trim()).setScale(2, RoundingMode.UNNECESSARY); }

        LocalDate fromValue() { return date(from); }

        LocalDate toValue() { return date(to); }

        static LocalDate date(String value) {
            if (value == null || value.isBlank()) return null;
            try {
                return LocalDate.parse(value.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
            }
        }
    }

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final RateService service;
    private final RateImportService imports;

    public RateController(RateService service, RateImportService imports) {
        this.service = service;
        this.imports = imports;
    }

    /** The rate import box: lines of grade,rate,from,to. */
    public record ImportForm(@NotNull @Size(max = 100_000) String text) {}

    /** How many rates an import set. */
    public record ImportResult(int set) {}

    @PostMapping("/import")
    public ImportResult importRates(@PathVariable @Pattern(regexp = ID) String sheet,
                                    @Valid @RequestBody ImportForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return new ImportResult(imports.importRates(sheet, user, body.text()));
    }

    @GetMapping
    public List<RateView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        List<String> chain = service.chain(sheet);
        List<RateView> views = new java.util.ArrayList<>();
        for (int level = 0; level < chain.size(); level++) {
            for (Rate r : service.list(chain.get(level))) views.add(RateView.of(r, level));
        }
        return views;
    }

    @PutMapping("/{grade}")
    public RateView set(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable Grade grade,
                        @Valid @RequestBody RateForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return RateView.of(service.set(sheet, user, grade, body.fromValue(), body.toValue(), body.rateValue()));
    }

    /** Which rate of the grade to withdraw: its from-date as YYYY-MM-DD, blank or absent for the one from the beginning. */
    public record WithdrawForm(@Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from) {
        LocalDate fromValue() { return RateForm.date(from); }
    }

    /** Withdraw the newest version of a grade's rate for a from-date (steward only): the rate in force again, or 204
     *  when no version is left. */
    @PostMapping("/{grade}/withdraw")
    public org.springframework.http.ResponseEntity<RateView> withdraw(@PathVariable @Pattern(regexp = ID) String sheet,
                                                                      @PathVariable Grade grade,
                                                                      @Valid @RequestBody WithdrawForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return service.withdraw(sheet, user, grade, body.fromValue())
                .map(r -> org.springframework.http.ResponseEntity.ok(RateView.of(r)))
                .orElseGet(() -> org.springframework.http.ResponseEntity.noContent().build());
    }
}
