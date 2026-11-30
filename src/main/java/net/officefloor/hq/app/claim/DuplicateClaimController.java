package net.officefloor.hq.app.claim;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets")
public class DuplicateClaimController {

    /** A duplicate line as the screen shows it: the date as YYYY-MM-DD, the amount as two-decimal text. */
    public record DuplicateView(String name, String date, String amount, int count) {
    }

    private final DuplicateClaimService service;

    public DuplicateClaimController(DuplicateClaimService service) {
        this.service = service;
    }

    /** The sheet's duplicate claims, people in list order, then by date, then by amount. */
    @GetMapping("/{id}/duplicate-claims")
    public List<DuplicateView> duplicates(@PathVariable String id) {
        return service.duplicates(id.trim()).stream()
                .map(d -> new DuplicateView(d.name(), d.date().toString(), d.amount().toPlainString(), d.count()))
                .toList();
    }
}
