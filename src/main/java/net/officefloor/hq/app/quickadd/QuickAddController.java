package net.officefloor.hq.app.quickadd;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/quick-add")
@Validated
public class QuickAddController {

    /** A quick-add as typed: the person's name and the claim's amount, under the forms' rules. */
    public record QuickAddRequest(@NotBlank @Size(max = 100) String user, @NotBlank @Size(max = 200) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount) {
    }

    /** The claim made and the person it was made for. */
    public record QuickAddView(Long claimId, Long personId) {
    }

    private final QuickAddService service;

    public QuickAddController(QuickAddService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QuickAddView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid QuickAddRequest request) {
        Claim claim = service.quickAdd(sheet, request.user(), request.name(), request.amount());
        return new QuickAddView(claim.getId(), claim.getPersonId());
    }
}
