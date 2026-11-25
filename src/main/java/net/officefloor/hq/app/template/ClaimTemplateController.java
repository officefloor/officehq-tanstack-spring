package net.officefloor.hq.app.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimComment;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimController.ClaimView;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's claim templates: list them, save one, and add a claim to a person from one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimTemplateController {

    /**
     * A template as its form submits it: a name that is not blank, and an amount the claim form would
     * take on its own (at most two decimals, not negative: a negative amount is a correction).
     */
    public record TemplateForm(@NotBlank @Size(max = 100) String name,
                               @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
                               @Size(max = 500) String note,
                               @NotBlank @Size(max = 100) String user) {}

    /** Which template to add a claim from, and who adds it. */
    public record FromTemplateForm(@NotBlank @Size(max = 100) String template, @NotBlank @Size(max = 100) String user) {}

    public record TemplateView(Long id, String name, String amount, String note) {
        static TemplateView of(ClaimTemplate t) {
            return new TemplateView(t.getId(), t.getName(), t.getAmount().toPlainString(), t.getNote());
        }
    }

    private final ClaimTemplateService service;
    private final ClaimService claims;
    private final RoleService roles;

    public ClaimTemplateController(ClaimTemplateService service, ClaimService claims, RoleService roles) {
        this.service = service;
        this.claims = claims;
        this.roles = roles;
    }

    @GetMapping("/templates")
    public List<TemplateView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(TemplateView::of).toList();
    }

    /** Saves a template; saving a name again replaces that template. */
    @PutMapping("/templates")
    public TemplateView save(@PathVariable String sheetId, @Valid @RequestBody TemplateForm form) {
        roles.requireEditor(sheetId, form.user());
        return TemplateView.of(service.save(sheetId, form.user(), form.name(), form.amount(), form.note()));
    }

    /** Adds a DRAFT claim to the person from the template, by every rule of the claim form. */
    @PostMapping("/people/{personId}/claims/from-template")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView addClaim(@PathVariable String sheetId, @PathVariable Long personId,
                              @Valid @RequestBody FromTemplateForm form) {
        roles.requireEditor(sheetId, form.user());
        Claim c = service.addClaim(sheetId, form.user(), personId, form.template());
        return ClaimView.of(c, claims.roundsOn(c), claims.log(c.getId()).stream().map(ClaimLogEntry::line).toList(),
                claims.comments(c.getId()).stream().map(ClaimComment::line).toList());
    }

    /** The same new name saved twice at once by two users: the second is refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadySaved() {}
}
