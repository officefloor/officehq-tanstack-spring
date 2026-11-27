package net.officefloor.hq.app.quickadd;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimController.ClaimView;
import net.officefloor.hq.app.claim.ClaimService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/quick-add")
@Validated
public class QuickAddController {

    /**
     * The quick-add bar: a person's name (required; matched to the sheet's people without regard to
     * case) and an amount, under the same rules as the person and claim forms.
     */
    public record QuickAddForm(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "\\s*\\d+(\\.\\d{1,2})?\\s*") String amount,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    private final QuickAddService service;
    private final ClaimService claims;

    public QuickAddController(QuickAddService service, ClaimService claims) {
        this.service = service;
        this.claims = claims;
    }

    @PostMapping
    public ClaimView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody QuickAddForm body) {
        Claim claim = service.add(sheet.trim(), body.name().trim(), body.amountValue(), body.by().trim());
        return ClaimView.of(claim, claims.log(sheet.trim(), claim.getId()),
                claims.comments(sheet.trim(), claim.getId()), claims.todayOf(sheet.trim()));
    }
}
