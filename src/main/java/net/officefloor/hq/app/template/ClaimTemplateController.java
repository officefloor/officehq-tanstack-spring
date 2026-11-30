package net.officefloor.hq.app.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimTemplateController {

    /** A template to save, by the signed-in user; a blank name or a bad amount is refused by the service. */
    public record TemplateRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String name,
            @Size(max = 40) String amount, @Size(max = 1000) String note) {
    }

    /** A template: its name, its amount with two decimals and its note. */
    public record TemplateView(String name, String amount, String note) {
        static TemplateView of(ClaimTemplate t) {
            return new TemplateView(t.getName(), t.getAmount().setScale(2).toPlainString(), t.getNote());
        }
    }

    /** A claim to make from the named template, by the signed-in user. */
    public record FromTemplateRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 200) String template) {
    }

    /** The claim made: its id. */
    public record MadeClaim(Long id) {
    }

    private final ClaimTemplateService service;

    public ClaimTemplateController(ClaimTemplateService service) {
        this.service = service;
    }

    @GetMapping("/claim-templates")
    public List<TemplateView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(TemplateView::of).toList();
    }

    @PostMapping("/claim-templates")
    public TemplateView save(@PathVariable String sheetId, @Valid @RequestBody TemplateRequest request) {
        return TemplateView.of(service.save(sheetId.trim(), request.user(), request.name(), request.amount(),
                request.note()));
    }

    @PostMapping("/people/{personId}/claims/from-template")
    @ResponseStatus(HttpStatus.CREATED)
    public MadeClaim addClaim(@PathVariable String sheetId, @PathVariable Long personId,
            @Valid @RequestBody FromTemplateRequest request) {
        return new MadeClaim(service.addClaim(sheetId.trim(), request.user(), personId, request.template()).getId());
    }
}
