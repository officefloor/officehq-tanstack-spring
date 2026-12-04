package net.officefloor.hq.app.rates;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's rates and set a grade's rate (from a date). Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    private final RateService rates;
    private final RateLookup lookup;
    private final RateImportService imports;
    private final CurrentUser currentUser;

    public RateController(RateService rates, RateLookup lookup, RateImportService imports, CurrentUser currentUser) {
        this.rates = rates;
        this.imports = imports;
        this.lookup = lookup;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<RateView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return rates.list(sheetId).stream().map(RateView::of).toList();
    }

    /**
     * The rates of the sheet's parent, its parent's parent and so on (up to three levels up),
     * nearest first: a grade with no rate in force on a date on this sheet takes theirs, in turn.
     */
    @GetMapping("/inherited")
    public List<List<RateView>> inherited(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return lookup.ancestorRates(sheetId);
    }

    @PutMapping
    public RateView set(@PathVariable String sheetId, @Valid @RequestBody RateRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return RateView.of(rates.set(sheetId, user, request.grade(), request.rate(), request.from(), request.to()));
    }

    /**
     * A steward withdraws the newest version of a grade's rate for a from-date (none: the rate with
     * no from-date); the version before it applies again, or the rate is gone. Refused 403/404.
     */
    @PostMapping("/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable String sheetId, @Valid @RequestBody RateWithdrawRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        rates.withdraw(sheetId, user, request.grade(), request.from());
    }

    /** The rate import box: a rate set per pasted line, all or none. */
    @PostMapping("/import")
    public RateImportResult importRates(@PathVariable String sheetId, @RequestBody RateImportRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return new RateImportResult(imports.importRates(sheetId, user, request.text()));
    }
}
