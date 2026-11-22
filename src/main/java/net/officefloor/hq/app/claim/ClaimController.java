package net.officefloor.hq.app.claim;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class ClaimController {

    /** A claim as entered: an amount with up to two decimals (negative only for a correction, which
     *  names the number of the settled claim it corrects); a null date is today. */
    public record ClaimRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount,
            LocalDate date, @Size(max = 1000) String note, @Size(max = 120) @Pattern(regexp = "[^\\s]+") String corrects) {
    }

    /** Who changes a claim's status. */
    public record StatusRequest(@NotBlank @Size(max = 100) String user) {
    }

    /** Who rejects a pending claim, and why. */
    public record RejectRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\r\\n]+") String reason) {
    }

    /** Who moves a claim, and the person it moves to. */
    public record ReassignRequest(@NotBlank @Size(max = 100) String user, @NotNull Long toPersonId) {
    }

    /** A claim; the amount is shown with two decimals. */
    public record ClaimView(Long id, Long personId, String amount, LocalDate date, String note, ClaimStatus status,
            String number, String openedBy, boolean stated, String corrects) {
        static ClaimView of(Claim c) {
            return new ClaimView(c.getId(), c.getPersonId(), money(c.getAmount()), c.getDate(), c.getNote(),
                    c.getStatus(), c.getNumber(), c.getOpenedBy(), c.isStated(),
                    c.getCorrects());
        }
    }

    /** Each person's claimed (by person id) and the sheet's claimed-total, with two decimals. */
    public record SummaryView(Map<Long, String> claimed, String total) {
    }

    private final ClaimService service;
    private final RollupService rollup;

    public ClaimController(ClaimService service, RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
    }

    /** The sheet's claims, newest first. */
    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet).stream().map(ClaimView::of).toList();
    }

    /** Each person's claimed and the sheet's claimed-total. */
    @GetMapping("/claims/summary")
    public SummaryView summary(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        ClaimService.Summary s = service.summary(sheet);
        return new SummaryView(
                s.claimed().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> money(e.getValue()))),
                money(s.total()));
    }

    /** Adds a claim to the person. */
    @PostMapping("/people/{personId}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimView add(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @RequestBody @Valid ClaimRequest request) {
        return ClaimView.of(rollup.change(sheet, request.user(),
                () -> service.add(sheet, request.user(), personId, request.amount(), request.date(), request.note(),
                        request.corrects())));
    }

    /** Edits a claim. */
    @PutMapping("/people/{personId}/claims/{id}")
    public ClaimView update(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid ClaimRequest request) {
        return ClaimView.of(rollup.change(sheet, request.user(),
                () -> service.update(sheet, request.user(), personId, id, request.amount(), request.date(), request.note(),
                        request.corrects())));
    }

    /** Opens a DRAFT claim. */
    @PostMapping("/people/{personId}/claims/{id}/open")
    public ClaimView open(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return ClaimView.of(rollup.change(sheet, request.user(),
                () -> service.changeStatus(sheet, request.user(), personId, id, ClaimStatus.OPEN)));
    }

    /** Settles an OPEN claim (a clerk's above the clerk limit goes PENDING instead). */
    @PostMapping("/people/{personId}/claims/{id}/settle")
    public ClaimView settle(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return ClaimView.of(rollup.change(sheet, request.user(),
                () -> service.changeStatus(sheet, request.user(), personId, id, ClaimStatus.SETTLED)));
    }

    /** Approves a PENDING claim: it is settled at its live due. */
    @PostMapping("/people/{personId}/claims/{id}/approve")
    public ClaimView approve(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return ClaimView.of(rollup.change(sheet, request.user(),
                () -> service.approve(sheet, request.user(), personId, id)));
    }

    /** Rejects a PENDING claim with a reason: it is OPEN again. */
    @PostMapping("/people/{personId}/claims/{id}/reject")
    public ClaimView reject(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid RejectRequest request) {
        return ClaimView.of(rollup.change(sheet, request.user(),
                () -> service.reject(sheet, request.user(), personId, id, request.reason())));
    }

    /** Voids a DRAFT, OPEN or PENDING claim. */
    @PostMapping("/people/{personId}/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid StatusRequest request) {
        return ClaimView.of(rollup.change(sheet, request.user(),
                () -> service.changeStatus(sheet, request.user(), personId, id, ClaimStatus.VOID)));
    }

    /** Moves a DRAFT, OPEN or PENDING claim to another person on the sheet (a steward only). */
    @PostMapping("/people/{personId}/claims/{id}/reassign")
    public ClaimView reassign(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long personId,
            @PathVariable Long id, @RequestBody @Valid ReassignRequest request) {
        return ClaimView.of(rollup.change(sheet, request.user(),
                () -> service.reassign(sheet, request.user(), personId, id, request.toPersonId())));
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }
}
