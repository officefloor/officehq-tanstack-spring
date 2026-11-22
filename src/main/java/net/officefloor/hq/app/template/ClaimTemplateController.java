package net.officefloor.hq.app.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/claim-templates")
@Validated
public class ClaimTemplateController {

    /** Who saves the template, and the template: an amount as the claim form takes one. */
    public record TemplateRequest(@NotBlank @Size(max = 100) String user, @Size(max = 100) String name,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @Size(max = 1000) @Pattern(regexp = "[^\\r\\n]*") String note) {
    }

    /** A template as shown: the amount with two decimals. */
    public record TemplateView(String name, String amount, String note) {
        static TemplateView of(ClaimTemplate t) {
            return new TemplateView(t.getName(), t.getAmount().setScale(2).toPlainString(), t.getNote());
        }
    }

    private final ClaimTemplateService service;

    public ClaimTemplateController(ClaimTemplateService service) {
        this.service = service;
    }

    /** The sheet's claim templates, by name. */
    @GetMapping
    public List<TemplateView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet).stream().map(TemplateView::of).toList();
    }

    /** Saves a template, replacing one of the same name; the templates as they now stand are returned. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<TemplateView> save(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid TemplateRequest request) {
        service.save(sheet, request.user(), request.name(), request.amount(), request.note());
        return list(sheet);
    }
}
