package net.officefloor.hq.app.quickadd;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import net.officefloor.hq.app.claim.Claim;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/quick-add")
public class QuickAddController {

    /** A quick-add: the person's name (as on the person form) and the claim's amount (as on the
     *  claim form). */
    public record QuickAddRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount) {
    }

    /** The claim made and the person it is for. */
    public record QuickAddView(long claimId, long personId, String amount, LocalDate date) {
        static QuickAddView of(Claim c) {
            return new QuickAddView(c.getId(), c.getPersonId(),
                    c.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), c.getDate());
        }
    }

    private final QuickAddService service;

    public QuickAddController(QuickAddService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QuickAddView add(@PathVariable String sheetId, @Valid @RequestBody QuickAddRequest request) {
        return QuickAddView.of(service.add(sheetId.trim(), request.user().trim(), request.name(), request.amount()));
    }

    /** Two quick-adds racing to create the same new person: the loser is refused like a duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
