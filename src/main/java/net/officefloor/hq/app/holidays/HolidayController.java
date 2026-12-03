package net.officefloor.hq.app.holidays;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's holidays and add one. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/holidays")
public class HolidayController {

    private final HolidayService holidays;
    private final CurrentUser currentUser;

    public HolidayController(HolidayService holidays, CurrentUser currentUser) {
        this.holidays = holidays;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<HolidayView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return holidays.views(sheetId);
    }

    /** Add a holiday; a date already on the list is 409, a bad date 400. */
    @PostMapping
    public HolidayView add(@PathVariable String sheetId, @Valid @RequestBody HolidayRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return HolidayView.of(holidays.add(sheetId, user, request.date()));
    }
}
