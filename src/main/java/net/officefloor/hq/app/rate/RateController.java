package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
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
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    /** A rate as entered: a grade and a percent of 0.00 or more with up to two decimals. */
    public record RateRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            @NotNull @DecimalMin("0.00") @Digits(integer = 5, fraction = 2) BigDecimal rate) {
    }

    /** A rate as the screen sees it; {@code rate} is a string with exactly two decimals. */
    public record RateView(String grade, String rate) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getRate().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
    }

    private final RateService service;

    public RateController(RateService service) {
        this.service = service;
    }

    /** The sheet's rates, one per grade that has one. */
    @GetMapping
    public List<RateView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(RateView::of).toList();
    }

    @PostMapping
    public RateView set(@PathVariable String sheetId, @Valid @RequestBody RateRequest request) {
        return RateView.of(service.set(sheetId.trim(), request.user().trim(), request.grade(), request.rate()));
    }

    /** Two users setting a grade's first rate at once: the loser is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void conflict() {
    }
}
