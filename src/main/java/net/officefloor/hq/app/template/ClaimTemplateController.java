package net.officefloor.hq.app.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimController.ClaimView;
import net.officefloor.hq.app.claim.ClaimService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class ClaimTemplateController {

    /** A template as the screen shows it: the amount always with two decimals. */
    public record TemplateView(Long id, String name, String amount, String note) {
        static TemplateView of(ClaimTemplate t) {
            return new TemplateView(t.getId(), t.getName(),
                    t.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), t.getNote());
        }
    }

    /** The template form: a name (blank is refused by the service), an amount as the claim form takes one, a note. */
    public record TemplateForm(
            @NotNull @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "\\s*\\d+(\\.\\d{1,2})?\\s*") String amount,
            @Size(max = 1000) String note,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }
    }

    /** A claim from a template: the template's name, and who adds it. */
    public record FromTemplateForm(@NotBlank @Size(max = 200) String template, @NotBlank @Size(max = 100) String by) {
    }

    private final ClaimTemplateService service;
    private final ClaimService claims;

    public ClaimTemplateController(ClaimTemplateService service, ClaimService claims) {
        this.service = service;
        this.claims = claims;
    }

    @GetMapping("/templates")
    public List<TemplateView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(TemplateView::of).toList();
    }

    @PostMapping("/templates")
    public TemplateView save(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody TemplateForm body) {
        return TemplateView.of(service.save(sheet.trim(), body.name(), body.amountValue(), body.note(),
                body.by().trim()));
    }

    @PostMapping("/people/{personId}/claims/from-template")
    public ClaimView addClaim(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @Valid @RequestBody FromTemplateForm body) {
        String s = sheet.trim();
        Claim claim = service.addClaim(s, personId, body.template(), body.by().trim());
        return ClaimView.of(claim, claims.log(s, claim.getId()), claims.comments(s, claim.getId()), claims.todayOf(s));
    }
}
