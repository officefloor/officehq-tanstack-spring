package net.officefloor.hq.app.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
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

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimTemplateController {

    /** A template as saved: a name, an amount with up to two decimals, and a note (may be empty). */
    public record TemplateRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 200) String name,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount, @Size(max = 1000) String note) {
    }

    /** A template as the screen sees it; {@code amount} has exactly two decimals. */
    public record TemplateView(String name, String amount, String note) {
        static TemplateView of(ClaimTemplate t) {
            return new TemplateView(t.getName(), t.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    t.getNote());
        }
    }

    /** A claim made from the named template. */
    public record FromTemplateRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 200) String template) {
    }

    /** The claim made: its id. */
    public record AddedClaim(long id) {
    }

    private final ClaimTemplateService service;
    private final AsOf asOf;
    private final HistoryService history;

    public ClaimTemplateController(ClaimTemplateService service, AsOf asOf, HistoryService history) {
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's templates, by name. */
    @GetMapping("/templates")
    public List<TemplateView> list(@PathVariable String sheetId) {
        LocalDate day = asOf.date().orElse(null);
        if (day != null) {
            return history.listAsOf(sheetId.trim(), ClaimTemplate.class, day).stream()
                    .sorted(Comparator.comparing(ClaimTemplate::getName)).map(TemplateView::of).toList();
        }
        return service.list(sheetId.trim()).stream().map(TemplateView::of).toList();
    }

    @PutMapping("/templates")
    public TemplateView save(@PathVariable String sheetId, @Valid @RequestBody TemplateRequest request) {
        return TemplateView.of(service.save(sheetId.trim(), request.user().trim(), request.name(), request.amount(),
                request.note()));
    }

    @PostMapping("/people/{personId}/claims/from-template")
    @ResponseStatus(HttpStatus.CREATED)
    public AddedClaim addClaim(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody FromTemplateRequest request) {
        Claim c = service.addClaim(sheetId.trim(), request.user().trim(), personId, request.template());
        return new AddedClaim(c.getId());
    }

    /** A concurrent first save of the same name hit the unique index: refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
