package net.officefloor.hq.app.due;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/due")
@Validated
public class DueController {

    /** Due by claim id, due-total by person id ("n/a" where the grade has no rate), the sheet's due-total, and due-total by period name. */
    public record DueView(Map<Long, String> claims, Map<Long, String> people, String total,
            Map<String, String> periods) {
    }

    private final DueService service;

    public DueController(DueService service) {
        this.service = service;
    }

    @GetMapping
    public DueView get(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        DueService.Dues d = service.dues(sheet);
        return new DueView(shown(d.claims()), shown(d.people()), d.total().toPlainString(),
                shown(d.periods()));
    }

    private static <K> Map<K, String> shown(Map<K, BigDecimal> values) {
        Map<K, String> out = new LinkedHashMap<>();
        values.forEach((k, v) -> out.put(k, v == null ? "n/a" : v.setScale(2).toPlainString()));
        return out;
    }
}
