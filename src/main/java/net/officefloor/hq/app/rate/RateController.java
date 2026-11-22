package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.person.Grade;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/rates")
@Validated
public class RateController {

    /** A rate as entered: a percent of 0.00 or more with up to two decimals. */
    public record RateRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @DecimalMin("0.00") @DecimalMax("99999.99") @Digits(integer = 5, fraction = 2) BigDecimal pct) {
    }

    /** A grade's rate, shown with two decimals. */
    public record RateView(Grade grade, String pct) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getPct().setScale(2).toPlainString());
        }
    }

    private final RateService service;

    public RateController(RateService service) {
        this.service = service;
    }

    /** The sheet's rates. */
    @GetMapping
    public List<RateView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet).stream().map(RateView::of).toList();
    }

    /** Sets the grade's rate. */
    @PutMapping("/{grade}")
    public RateView set(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Grade grade,
            @RequestBody @Valid RateRequest request) {
        return RateView.of(service.set(sheet, request.user(), grade, request.pct()));
    }
}
