package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    /** A rate as entered: a percent 0.00 or more, with up to two decimals. */
    public record RateRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @Pattern(regexp = "\\s*\\d{1,5}(\\.\\d{1,2})?\\s*") String pct,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String to) {

        BigDecimal pctValue() {
            return new BigDecimal(pct.trim()).setScale(2);
        }

        /** The from-date entered, or null when blank (from the beginning of time). */
        LocalDate fromValue() {
            return date(from);
        }

        /** The to-date entered, or null when blank (no end). */
        LocalDate toValue() {
            return date(to);
        }

        private static LocalDate date(String value) {
            if (value == null || value.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(value.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + value);
            }
        }
    }

    /** A grade's rate, its percent with two decimals, from a date (YYYY-MM-DD; null from the beginning
     *  of time) through a date (null: no end); `level` 0 for the sheet's own, else how many levels up
     *  the ancestor sheet it falls back to is (1: the parent); `version` its version count (the
     *  number of its newest version, the one shown); `forwardAfter` set for a forward-only rate (saved
     *  with a from-date on or after the sheet's today): it applies only to claims whose added mark is
     *  above it (null: to every claim). */
    public record RateView(String grade, String pct, String from, String to, int level, int version,
            Long forwardAfter) {
        static RateView of(Rate rate) {
            return of(rate, 0);
        }

        static RateView of(Rate rate, int level) {
            return new RateView(rate.getGrade(), rate.getPct().setScale(2).toPlainString(),
                    rate.getFrom() == null ? null : rate.getFrom().toString(),
                    rate.getTo() == null ? null : rate.getTo().toString(), level, rate.getVersion(),
                    rate.getForwardAfter());
        }
    }

    private final RateService service;

    public RateController(RateService service) {
        this.service = service;
    }

    @GetMapping
    public List<RateView> list(@PathVariable String sheetId) {
        String id = sheetId.trim();
        List<RateView> all = new java.util.ArrayList<>(service.list(id).stream().map(RateView::of).toList());
        service.inherited(id).forEach(i -> all.add(RateView.of(i.rate(), i.level())));
        return all;
    }

    @PutMapping("/{grade:[A-Z]{1,3}}")
    public RateView set(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody RateRequest request) {
        return RateView.of(service.set(sheetId.trim(), request.user(), grade, request.fromValue(), request.toValue(),
                request.pctValue()));
    }

    /** Withdraw the newest version of a grade's rate from a date (`start`: from the beginning of
     *  time); a steward only. */
    public record WithdrawRequest(@NotBlank @Size(max = 200) String user) {
    }

    @PostMapping("/{grade:[A-Z]{1,3}}/{from}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable String sheetId, @PathVariable String grade, @PathVariable String from,
            @Valid @RequestBody WithdrawRequest request) {
        String user = request.user();
        LocalDate date;
        if ("start".equals(from.trim())) {
            date = null;
        } else {
            try {
                date = LocalDate.parse(from.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + from);
            }
        }
        service.withdraw(sheetId.trim(), user.trim(), grade, date);
    }

    /** A rate preview: how many claims would show a different due, and the sum of the differences
     *  (two decimals, negative when lower). */
    public record PreviewView(int count, String diff) {
    }

    /** Preview a candidate rate for a grade on every date; saves nothing. */
    @GetMapping("/{grade:[A-Z]{1,3}}/preview")
    public PreviewView preview(@PathVariable String sheetId, @PathVariable String grade, @RequestParam String pct) {
        String value = pct.trim();
        if (!value.matches("\\d{1,5}(\\.\\d{1,2})?")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a rate: " + pct);
        }
        RateService.Preview preview = service.preview(sheetId.trim(), grade, new BigDecimal(value).setScale(2));
        return new PreviewView(preview.count(), preview.diff().toPlainString());
    }
}
