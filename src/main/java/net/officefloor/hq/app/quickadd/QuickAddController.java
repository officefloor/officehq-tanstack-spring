package net.officefloor.hq.app.quickadd;

import net.officefloor.hq.app.access.AccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import net.officefloor.hq.app.claim.Claim;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/quick-add")
public class QuickAddController {

    /** The bar's fields: a person's name (as the person form takes it) and a claim amount (as the claim form takes it). */
    public record QuickAddRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "\\s*\\d{1,12}(\\.\\d{1,2})?\\s*") String amount,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal amountValue() {
            return new BigDecimal(amount.strip()).setScale(2);
        }
    }

    /** The claim added: its id and the person it was added to. */
    public record QuickAddView(long claimId, long personId) {
        static QuickAddView of(Claim c) {
            return new QuickAddView(c.getId(), c.getPersonId());
        }
    }

    private final QuickAddService service;
    private final AccessService access;

    public QuickAddController(QuickAddService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QuickAddView add(@PathVariable String sheetId, @Valid @RequestBody QuickAddRequest request) {
        access.requireEditor(sheetId, request.user());
        return QuickAddView.of(service.quickAdd(sheetId, request.name(), request.amountValue(), request.user()));
    }
}
