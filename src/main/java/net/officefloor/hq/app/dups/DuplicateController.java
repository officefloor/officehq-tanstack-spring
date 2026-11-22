package net.officefloor.hq.app.dups;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/duplicates")
@Validated
public class DuplicateController {

    /** One group of duplicate claims: the person's name, the date, the amount and how many. */
    public record DuplicateView(String name, String date, String amount, int count) {
    }

    private final DuplicateService service;

    public DuplicateController(DuplicateService service) {
        this.service = service;
    }

    @GetMapping
    public List<DuplicateView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.duplicates(sheet.strip()).stream()
                .map(d -> new DuplicateView(d.name(), d.date().toString(), d.amount().setScale(2).toPlainString(),
                        d.count()))
                .toList();
    }
}
