package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class ClaimController {

    /** A claim as the screen shows it: the amount always with two decimals. */
    public record ClaimView(Long id, Long personId, String amount, LocalDate date, String note,
            ClaimStatus status, String number, String settledDue, String openedBy, boolean stated,
            String statedDue, String corrects, LocalDate roundOn, LocalDate dueBy) {
        public static ClaimView of(Claim c) {
            return of(c, c.getDate());
        }

        /** The view, with the date its live figures round by (a correction's: its corrected claim's). */
        public static ClaimView of(Claim c, LocalDate roundOn) {
            return new ClaimView(c.getId(), c.getPersonId(),
                    c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), c.getDate(), c.getNote(),
                    c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().setScale(2).toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().setScale(2).toPlainString(),
                    c.getCorrects(), roundOn, c.getDueBy());
        }
    }

    /**
     * The claim form: an amount (up to two decimals; a negative one is a correction), a date
     * (yyyy-mm-dd; blank takes the sheet's today), a note (may be empty) and, for a correction, the
     * number of the settled claim it corrects (blank: none).
     */
    public record ClaimForm(
            @NotNull @Pattern(regexp = "\\s*-?\\d+(\\.\\d{1,2})?\\s*") String amount,
            @Size(max = 20) String date,
            @Size(max = 1000) String note,
            @Size(max = 120) String corrects,
            @NotBlank @Size(max = 100) String by) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.trim()).setScale(2, RoundingMode.UNNECESSARY);
        }

        LocalDate dateValue() {
            if (date == null || date.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date must be yyyy-mm-dd");
            }
        }

        String correctsValue() {
            return corrects == null || corrects.isBlank() ? null : corrects.trim();
        }

        String noteValue() {
            return note == null ? "" : note.trim();
        }
    }

    /** Who is changing a claim's status. */
    public record ByForm(@NotBlank @Size(max = 100) String by) {
    }

    /** Who is rejecting a PENDING claim, and why (a reason is required). */
    public record RejectForm(@NotBlank @Size(max = 500) String reason, @NotBlank @Size(max = 100) String by) {
    }

    /** Who is moving a claim, and the person (by id) it moves to. */
    public record ReassignForm(@NotNull Long personId, @NotBlank @Size(max = 100) String by) {
    }

    /** The claims selected for a bulk action, and who takes it. */
    public record BulkForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @NotBlank @Size(max = 100) String by) {
    }

    /** What a bulk open did: how many it opened and how many it refused. */
    public record BulkOpenResult(int opened, int refused) {
    }

    private final ClaimService service;
    private final ClaimBulkService bulk;

    public ClaimController(ClaimService service, ClaimBulkService bulk) {
        this.service = service;
        this.bulk = bulk;
    }

    /** Open the selected claims together, in list order; each that cannot be opened is refused. */
    @PostMapping("/claims/bulk-open")
    public BulkOpenResult bulkOpen(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkForm body) {
        ClaimBulkService.Result r = bulk.open(sheet.trim(), body.ids(), body.by().trim());
        return new BulkOpenResult(r.done(), r.refused());
    }

    /** Every claim on the sheet, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        List<Claim> all = service.list(sheet.trim());
        return all.stream().map(c -> ClaimView.of(c, RollupService.roundOn(c, all))).toList();
    }

    @PostMapping("/people/{personId}/claims")
    public ClaimView add(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @Valid @RequestBody ClaimForm body) {
        LocalDate date = body.dateValue();
        return ClaimView.of(service.add(sheet.trim(), personId, body.amountValue(), date, body.noteValue(),
                body.correctsValue(), body.by().trim()));
    }

    /** Edit a DRAFT claim; any other claim is refused (409). */
    @PutMapping("/claims/{id}")
    public ClaimView edit(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ClaimForm body) {
        LocalDate date = body.dateValue();
        return ClaimView.of(service.edit(sheet.trim(), id, body.amountValue(), date, body.noteValue(),
                body.correctsValue(), body.by().trim()));
    }

    /** Open a DRAFT claim. */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return ClaimView.of(service.changeStatus(sheet.trim(), id, ClaimStatus.OPEN, body.by().trim()));
    }

    /** Settle an OPEN claim (a clerk above the clerk limit makes it PENDING). */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return ClaimView.of(service.changeStatus(sheet.trim(), id, ClaimStatus.SETTLED, body.by().trim()));
    }

    /** Approve a PENDING claim (a steward other than who opened it): it becomes SETTLED. */
    @PostMapping("/claims/{id}/approve")
    public ClaimView approve(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return ClaimView.of(service.approve(sheet.trim(), id, body.by().trim()));
    }

    /** Reject a PENDING claim with a reason (a steward): it goes back to OPEN. */
    @PostMapping("/claims/{id}/reject")
    public ClaimView reject(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody RejectForm body) {
        return ClaimView.of(service.reject(sheet.trim(), id, body.reason().trim(), body.by().trim()));
    }

    /** Move a DRAFT, OPEN or PENDING claim to another person (a steward). */
    @PostMapping("/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ReassignForm body) {
        return ClaimView.of(service.reassign(sheet.trim(), id, body.personId(), body.by().trim()));
    }

    /** Void a DRAFT, OPEN or PENDING claim. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ByForm body) {
        return ClaimView.of(service.changeStatus(sheet.trim(), id, ClaimStatus.VOID, body.by().trim()));
    }
}
