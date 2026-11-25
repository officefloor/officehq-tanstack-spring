package net.officefloor.hq.app.quickadd;

import net.officefloor.hq.app.role.RoleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import net.officefloor.hq.app.claim.ClaimController.ClaimView;
import net.officefloor.hq.app.claim.ClaimLogEntry;
import net.officefloor.hq.app.claim.ClaimService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The quick-add bar on the people list: a name and an amount make a DRAFT claim (see {@link QuickAddService}). */
@RestController
@RequestMapping("/api/sheets/{sheetId}/quick-add")
public class QuickAddController {

    /**
     * The bar's fields. A blank name is refused (400), as is an amount that is missing, below 0.00
     * or with more than two decimals; a claim dated in a closed period is refused (409).
     */
    public record QuickAddForm(
            @NotBlank @Size(max = 100) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotBlank @Size(max = 100) String user) {}

    private final QuickAddService service;
    private final ClaimService claims;

    private final RoleService roles;

    public QuickAddController(QuickAddService service, ClaimService claims, RoleService roles) {
        this.roles = roles;
        this.service = service;
        this.claims = claims;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable String sheetId, @Valid @RequestBody QuickAddForm form) {
        roles.requireEditor(sheetId, form.user());
        // A quick-added claim is never a correction: it rounds by its own date.
        var claim = service.add(sheetId, form.user(), form.name(), form.amount());
        return ClaimView.of(claim, claim.getDate(),
                claims.log(claim.getId()).stream().map(ClaimLogEntry::line).toList());
    }

    /** A new person that lost a race for its name to another user's add is refused like a duplicate name. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void nameTaken() {}
}
