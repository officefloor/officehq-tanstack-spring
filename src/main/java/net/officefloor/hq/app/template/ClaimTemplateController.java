package net.officefloor.hq.app.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's claim templates: listing them and saving one. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimTemplateController {

    /** A template as the screen shows it: the amount with two decimals. */
    public record TemplateView(long id, String name, String amount, String note) {
        static TemplateView of(ClaimTemplate t) {
            return new TemplateView(t.getId(), t.getName(), t.getAmount().setScale(2).toPlainString(), t.getNote());
        }
    }

    /** The name (required, one line), the amount (as for a claim) and the note (may be empty). */
    public record TemplateRequest(
            @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\r\\n]*") String name,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @Size(max = 1000) String note) {}

    private final ClaimTemplateService service;
    public ClaimTemplateController(ClaimTemplateService service) {
        this.service = service;
    }

    @GetMapping("/templates")
    public List<TemplateView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.list(sheetId, user.trim()).stream().map(TemplateView::of).toList();
    }

    @PostMapping("/templates")
    public TemplateView save(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid TemplateRequest body) {
        return TemplateView.of(service.save(sheetId, user.trim(), body.name(), body.amount(), body.note()));
    }
}
