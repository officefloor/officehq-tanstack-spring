package net.officefloor.hq.app.statement;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The statements taken on a sheet. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class StatementController {

    private final StatementService service;
    private final StatementAsOfService asOfService;

    public StatementController(StatementService service, StatementAsOfService asOfService) {
        this.service = service;
        this.asOfService = asOfService;
    }

    /** A statement request: the date it is taken as of (yyyy-mm-dd; absent or null: now). */
    public record TakeRequest(LocalDate asOf) {
    }

    /** Each person with a statement: their statement count, and the last one's due-total and date. */
    @GetMapping("/statements")
    public List<StatementService.Summary> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return service.list(sheetId, userOf(user));
    }

    /** Take a statement for the person, now or as of a date on or before the sheet's today. */
    @PostMapping("/people/{personId}/statements")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void take(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody(required = false) TakeRequest request) {
        if (request != null && request.asOf() != null) {
            asOfService.take(sheetId, userOf(user), personId, request.asOf());
        } else {
            service.take(sheetId, userOf(user), personId);
        }
    }

    /** Cancel the person's last statement (a steward). */
    @DeleteMapping("/people/{personId}/statements/last")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long personId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        service.cancel(sheetId, userOf(user), personId);
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
