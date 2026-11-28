package net.officefloor.hq.app.claim;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}")
@Validated
public class DuplicateClaimController {

    private final DuplicateClaimService service;

    public DuplicateClaimController(DuplicateClaimService service) {
        this.service = service;
    }

    /** The sheet's duplicate claims: one line "<name> <date> <amount> x<count>" per person, date and amount claimed twice or more. */
    @GetMapping("/duplicate-claims")
    public List<String> duplicates(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.lines(sheet.trim());
    }
}
