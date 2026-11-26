package net.officefloor.hq.app.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimTemplateController {

    /** A template as its form sends it: the amount as the claim form takes one (no correction). */
    public record TemplateRequest(@NotNull @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "\\s*\\d{1,12}(\\.\\d{1,2})?\\s*") String amount,
            @Size(max = 2000) String note, @NotBlank @Size(max = 200) String user) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.strip()).setScale(2);
        }
    }

    /** A template as the screen shows it; the amount always carries two decimals. */
    public record TemplateView(long id, String name, String amount, String note) {
        static TemplateView of(ClaimTemplate t) {
            return new TemplateView(t.getId(), t.getName(), t.getAmount().setScale(2).toPlainString(), t.getNote());
        }
    }

    private final ClaimTemplateService service;
    private final AccessService access;

    public ClaimTemplateController(ClaimTemplateService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's claim templates, by name. */
    @GetMapping("/templates")
    public List<TemplateView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(TemplateView::of).toList();
    }

    /** Save a template; saving a name again replaces it. */
    @PostMapping("/templates")
    public TemplateView save(@PathVariable String sheetId, @Valid @RequestBody TemplateRequest request) {
        access.requireEditor(sheetId, request.user());
        return TemplateView.of(service.save(sheetId, request.name(), request.amountValue(), request.note(),
                request.user()));
    }
}
