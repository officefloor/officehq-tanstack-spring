package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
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

@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimController {

    /**
     * A claim's fields as the form sends them. The amount is a number with up to two decimals; a
     * negative one is a correction and must name, in {@code corrects}, the number of a settled claim of
     * the same person; a missing date takes the sheet's today; the note may be empty.
     */
    public record ClaimRequest(
            @NotNull @Pattern(regexp = "\\s*-?\\d{1,12}(\\.\\d{1,2})?\\s*") String amount,
            LocalDate date,
            @Size(max = 2000) String note,
            @Positive Long corrects,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.strip()).setScale(2);
        }
    }

    /** Who asks for a claim's status change. */
    public record StatusRequest(@NotBlank @Size(max = 200) String user) {
    }

    /**
     * A claim as the screen shows it; the amount always carries two decimals. {@code settledDue} is the
     * due fixed when the claim was settled, or null when its due is live;
     * {@code openedBy} is the user who opened it, or null if never opened; {@code stated} whether its
     * person's last statement bound it, to {@code statedDue} (null: n/a); {@code corrects} the number a correction corrects, else null.
     */
    public record ClaimView(long id, long personId, String amount, LocalDate date, String note, ClaimStatus status,
            Long number, String settledDue, String openedBy, boolean stated, String statedDue, Long corrects) {
        static ClaimView of(Claim c) {
            return new ClaimView(c.getId(), c.getPersonId(), c.getAmount().setScale(2).toPlainString(),
                    c.getDate(), c.getNote(), c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().setScale(2).toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().setScale(2).toPlainString(),
                    c.getCorrects());
        }
    }

    private final ClaimService service;

    public ClaimController(ClaimService service) {
        this.service = service;
    }

    /** The sheet's claims, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(ClaimView::of).toList();
    }

    /** Add a claim to a person on the sheet. */
    @PostMapping("/people/{personId}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody ClaimRequest request) {
        return ClaimView.of(service.add(sheetId, personId, request.amountValue(), request.date(), request.note(), request.corrects(), request.user()));
    }

    /** Change a claim's amount, date and note. */
    @PutMapping("/claims/{id}")
    public ClaimView update(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ClaimRequest request) {
        return ClaimView.of(service.update(sheetId, id, request.amountValue(), request.date(), request.note(), request.corrects(), request.user()));
    }

    /** Open a DRAFT claim. */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        return ClaimView.of(service.changeStatus(sheetId, id, ClaimStatus.OPEN, request.user()));
    }

    /** Settle an OPEN claim; refused for the user who opened it. */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        return ClaimView.of(service.changeStatus(sheetId, id, ClaimStatus.SETTLED, request.user()));
    }

    /** Void a DRAFT or OPEN claim. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody StatusRequest request) {
        return ClaimView.of(service.changeStatus(sheetId, id, ClaimStatus.VOID, request.user()));
    }
}
