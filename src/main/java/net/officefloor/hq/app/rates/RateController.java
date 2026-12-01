package net.officefloor.hq.app.rates;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's rates and set a grade's rate (from a date). Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/rates")
public class RateController {

    private final RateService rates;
    private final CurrentUser currentUser;

    public RateController(RateService rates, CurrentUser currentUser) {
        this.rates = rates;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<RateView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return rates.list(sheetId).stream().map(RateView::of).toList();
    }

    @PutMapping
    public RateView set(@PathVariable String sheetId, @Valid @RequestBody RateRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return RateView.of(rates.set(sheetId, user, request.grade(), request.rate(), request.from(), request.to()));
    }
}
