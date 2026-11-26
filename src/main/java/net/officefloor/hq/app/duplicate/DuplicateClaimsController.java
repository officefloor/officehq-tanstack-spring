package net.officefloor.hq.app.duplicate;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's duplicate claims report. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/claims/duplicates")
public class DuplicateClaimsController {

    private final DuplicateClaimsService duplicates;

    public DuplicateClaimsController(DuplicateClaimsService duplicates) {
        this.duplicates = duplicates;
    }

    /** One line {@code <name> <date> <amount> x<count>} per duplicated person, date and amount. */
    @GetMapping
    public List<String> list(@PathVariable String sheetId) {
        return duplicates.list(sheetId);
    }
}
