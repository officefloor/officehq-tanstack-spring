package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The claims on a sheet: list them (newest first), add one to a person, edit one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimController {

    /**
     * A claim's fields as the form submits them. The amount is required, 0.00 or more, with at most
     * two decimals (otherwise 400); a missing date takes the sheet's today; the note may be empty.
     */
    public record ClaimForm(
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            LocalDate date,
            @Size(max = 500) String note,
            @NotBlank @Size(max = 100) String user) {}

    public record ClaimView(Long id, Long personId, String amount, LocalDate date, String note) {
        static ClaimView of(Claim c) {
            return new ClaimView(c.getId(), c.getPersonId(), c.getAmount().toPlainString(), c.getDate(), c.getNote());
        }
    }

    private final ClaimService service;

    public ClaimController(ClaimService service) {
        this.service = service;
    }

    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(ClaimView::of).toList();
    }

    @PostMapping("/people/{personId}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable String sheetId, @PathVariable Long personId,
                         @Valid @RequestBody ClaimForm form) {
        return ClaimView.of(service.add(sheetId, form.user(), personId, form.amount(), form.date(), form.note()));
    }

    @PutMapping("/claims/{id}")
    public ClaimView edit(@PathVariable String sheetId, @PathVariable Long id,
                          @Valid @RequestBody ClaimForm form) {
        return ClaimView.of(service.edit(sheetId, form.user(), id, form.amount(), form.date(), form.note()));
    }
}
