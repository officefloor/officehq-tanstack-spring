package net.officefloor.hq.app.rate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    /** A rate as the form sends it: a percent, 0.00 or more, with at most two decimals. */
    public record RateRequest(
            @NotNull @Pattern(regexp = "\\s*\\d{1,5}(\\.\\d{1,2})?\\s*") String pct,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal pctValue() {
            return new BigDecimal(pct.strip()).setScale(2);
        }
    }

    /** A grade's rate as the screen shows it; the percent always carries two decimals. */
    public record RateView(String grade, String pct) {
        static RateView of(Rate r) {
            return new RateView(r.getGrade(), r.getPct().setScale(2).toPlainString());
        }
    }

    private final RateService service;

    public RateController(RateService service) {
        this.service = service;
    }

    /** The sheet's rates; a grade without one is left out. */
    @GetMapping
    public List<RateView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(RateView::of).toList();
    }

    /** Set a grade's rate. */
    @PutMapping("/{grade:[ABC]}")
    public RateView set(@PathVariable String sheetId, @PathVariable String grade,
            @Valid @RequestBody RateRequest request) {
        return RateView.of(service.set(sheetId, grade, request.pctValue(), request.user()));
    }
}
