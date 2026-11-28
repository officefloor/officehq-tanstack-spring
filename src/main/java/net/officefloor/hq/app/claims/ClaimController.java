package net.officefloor.hq.app.claims;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** People's claims on a sheet: listed newest first, added from a person's row and edited through the same form. */
@RestController
@RequestMapping("/api/sheets/{sheet}")
public class ClaimController {

    /** A claim as the screen shows it: the amount with two decimals, the date as YYYY-MM-DD, its status, its number (null when none),
     *  the due fixed when it was settled (null when not settled, or settled while its grade had no rate), and who opened it
     *  (null when never opened), whether its person's latest statement bound it and the figure it bound it to
     *  (null when unbound, or bound while n/a). */
    public record ClaimView(long id, long personId, String amount, String date, String note, ClaimStatus status,
                            Integer number, String settledDue, String openedBy, boolean stated,
                            String statedDue, Integer corrects) {
        static ClaimView of(Claim c) {
            return new ClaimView(c.getId(), c.getPersonId(), c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getDate().toString(), c.getNote(), c.getStatus(), c.getNumber(),
                    c.getSettledDue() == null ? null : c.getSettledDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getOpenedBy(), c.isStated(),
                    c.getStatedDue() == null ? null : c.getStatedDue().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                    c.getCorrects());
        }
    }

    /** An amount with up to two decimals — negative for a correction, which names by number the claim it corrects in
     *  {@code corrects} (blank: none); a blank date takes the sheet's today. */
    public record ClaimForm(@NotNull @Pattern(regexp = "\\s*-?\\d{1,10}(\\.\\d{1,2})?\\s*") String amount,
                            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String date,
                            @Size(max = 1000) String note,
                            @Pattern(regexp = "\\s*(\\d{1,9})?\\s*") String corrects) {
        BigDecimal amountValue() { return new BigDecimal(amount.trim()); }
        Integer correctsValue() { return corrects == null || corrects.isBlank() ? null : Integer.valueOf(corrects.trim()); }
    }

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    /** The quick-add bar: a person's name (added with grade A when not on the sheet) and an amount. */
    public record QuickAddForm(@NotBlank @Size(max = 200) String name,
                               @NotNull @Pattern(regexp = "\\s*\\d{1,10}(\\.\\d{1,2})?\\s*") String amount) {
        BigDecimal amountValue() { return new BigDecimal(amount.trim()); }
    }

    private final ClaimService service;
    private final QuickAddService quickAdd;

    public ClaimController(ClaimService service, QuickAddService quickAdd) {
        this.service = service;
        this.quickAdd = quickAdd;
    }

    /** Quick-add a DRAFT claim, dated the sheet's today with an empty note, for the named person. */
    @PostMapping("/quick-add")
    public ClaimView quickAdd(@PathVariable @Pattern(regexp = ID) String sheet,
                              @Valid @RequestBody QuickAddForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return ClaimView.of(quickAdd.quickAdd(sheet, user, body.name(), body.amountValue()));
    }

    /** A quick-add that raced another to add the same new name is caught by the store's unique key: refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> nameInUse(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @GetMapping("/claims")
    public List<ClaimView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet).stream().map(ClaimView::of).toList();
    }

    @PostMapping("/people/{personId}/claims")
    public ClaimView add(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long personId,
                         @Valid @RequestBody ClaimForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return ClaimView.of(service.add(sheet, user, personId, body.amountValue(), body.date(), body.note(), body.correctsValue()));
    }

    @PutMapping("/claims/{id}")
    public ClaimView update(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                            @Valid @RequestBody ClaimForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return ClaimView.of(service.update(sheet, user, id, body.amountValue(), body.date(), body.note(), body.correctsValue()));
    }

    /** Open a DRAFT claim. */
    @PostMapping("/claims/{id}/open")
    public ClaimView open(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return ClaimView.of(service.changeStatus(sheet, CurrentUser.require(session), id, ClaimStatus.OPEN));
    }

    /** Settle an OPEN claim. */
    @PostMapping("/claims/{id}/settle")
    public ClaimView settle(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return ClaimView.of(service.changeStatus(sheet, CurrentUser.require(session), id, ClaimStatus.SETTLED));
    }

    /** Void a DRAFT or OPEN claim. */
    @PostMapping("/claims/{id}/void")
    public ClaimView voidClaim(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id, HttpSession session) {
        return ClaimView.of(service.changeStatus(sheet, CurrentUser.require(session), id, ClaimStatus.VOID));
    }
}
