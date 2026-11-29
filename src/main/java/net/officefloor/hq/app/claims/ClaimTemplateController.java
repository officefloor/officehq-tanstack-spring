package net.officefloor.hq.app.claims;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's claim templates: saved from a form, and used from a person's row to add a DRAFT claim. */
@RestController
@RequestMapping("/api/sheets/{sheet}")
public class ClaimTemplateController {

    /** A template as the screen shows it: the amount with two decimals. */
    public record TemplateView(String name, String amount, String note) {
        static TemplateView of(ClaimTemplate t) {
            return new TemplateView(t.getName(), t.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), t.getNote());
        }
    }

    /** A name, an amount the claim form accepts without a correction (0.00 or more, up to two decimals) and a note. */
    public record TemplateForm(@Size(max = 200) String name,
                               @NotNull @Pattern(regexp = "\\s*\\d{1,10}(\\.\\d{1,2})?\\s*") String amount,
                               @Size(max = 1000) String note) {
        BigDecimal amountValue() { return new BigDecimal(amount.trim()); }
    }

    /** The template a claim is made from, by name. */
    public record FromTemplateForm(@NotNull @Size(max = 200) String name) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final ClaimTemplateService service;
    private final ClaimController claims;

    public ClaimTemplateController(ClaimTemplateService service, ClaimController claims) {
        this.service = service;
        this.claims = claims;
    }

    @GetMapping("/templates")
    public List<TemplateView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet).stream().map(TemplateView::of).toList();
    }

    @PostMapping("/templates")
    public TemplateView save(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody TemplateForm body,
                             HttpSession session) {
        String user = CurrentUser.require(session);
        return TemplateView.of(service.save(sheet, user, body.name(), body.amountValue(), body.note()));
    }

    @PostMapping("/people/{personId}/claims/from-template")
    public ClaimController.ClaimView claimFrom(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long personId,
                                               @Valid @RequestBody FromTemplateForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return claims.view(service.claimFrom(sheet, user, personId, body.name()));
    }

    /** A save that raced another to the same new name: refused, nothing written. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> refused(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
