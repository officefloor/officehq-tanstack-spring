package net.officefloor.hq.app.due;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/compare")
@Validated
public class SheetCompareController {

    private final SheetCompareService service;

    public SheetCompareController(SheetCompareService service) {
        this.service = service;
    }

    /** The comparison lines, one per grade; none when the other sheet does not exist. */
    @GetMapping
    public List<String> compare(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestParam(defaultValue = "") @Size(max = 100) String other) {
        String o = other.strip();
        if (o.isEmpty()) {
            return List.of();
        }
        return service.compare(sheet.strip(), o);
    }
}
