package net.officefloor.hq.app.period;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/openings")
public class OpeningImportController {

    /** An import of opening balances, made by the signed-in user: lines of name,period,amount. */
    public record OpeningImportRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200_000) String text) {
    }

    /** How many pasted lines went through. */
    public record OpeningImportResult(int imported) {
    }

    private final OpeningImportService service;

    public OpeningImportController(OpeningImportService service) {
        this.service = service;
    }

    /** The sheet's opening balances: by period id, each person's (by person id, two decimals). */
    @GetMapping
    public java.util.Map<Long, java.util.Map<Long, String>> list(@PathVariable String sheetId) {
        java.util.Map<Long, java.util.Map<Long, String>> view = new java.util.TreeMap<>();
        service.list(sheetId.trim()).forEach((period, byPerson) -> {
            java.util.Map<Long, String> amounts = new java.util.TreeMap<>();
            byPerson.forEach((person, amount) -> amounts.put(person, amount.setScale(2).toPlainString()));
            view.put(period, amounts);
        });
        return view;
    }

    @PostMapping("/import")
    @ResponseStatus(HttpStatus.CREATED)
    public OpeningImportResult importOpenings(@PathVariable String sheetId, @Valid @RequestBody OpeningImportRequest request) {
        return new OpeningImportResult(service.importOpenings(sheetId.trim(), request.user(), request.text()));
    }
}
