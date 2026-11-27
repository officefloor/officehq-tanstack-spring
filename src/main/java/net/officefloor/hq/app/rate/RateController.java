package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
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

    /** A grade's rate as the screen shows it: the percent always with two decimals. */
    public record RateView(String grade, String pct) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getPct().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
    }

    /** The rate form: a percent (0.00 or more, up to two decimals). */
    public record RateForm(
            @NotNull @Pattern(regexp = "\\s*\\d{1,7}(\\.\\d{1,2})?\\s*") String pct,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal pctValue() {
            return new BigDecimal(pct.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    private final RateService service;

    public RateController(RateService service) {
        this.service = service;
    }

    @GetMapping
    public List<RateView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(RateView::of).toList();
    }

    @PutMapping("/{grade}")
    public RateView set(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @Pattern(regexp = "[ABC]") String grade, @Valid @RequestBody RateForm body) {
        return RateView.of(service.set(sheet.trim(), grade, body.pctValue(), body.by().trim()));
    }
}
