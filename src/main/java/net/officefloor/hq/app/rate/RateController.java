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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
     *  of time) through a date (null: no end). */
    public record RateView(String grade, String pct, String from, String to) {
        static RateView of(Rate rate) {
            return new RateView(rate.getGrade(), rate.getPct().setScale(2).toPlainString(),
                    rate.getFrom() == null ? null : rate.getFrom().toString(),
                    rate.getTo() == null ? null : rate.getTo().toString());
        }
    }

    private final RateService service;

    public RateController(RateService service) {
        this.service = service;
    }

    @GetMapping
    public List<RateView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(RateView::of).toList();
    }

    @PutMapping("/{grade:[ABC]}")
    public RateView set(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody RateRequest request) {
        return RateView.of(service.set(sheetId.trim(), request.user(), grade, request.fromValue(), request.toValue(),
                request.pctValue()));
    }
}
