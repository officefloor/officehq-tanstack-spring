package net.officefloor.hq.app.crews;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's crews, add one, and add a member to one. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/crews")
public class CrewController {

    private final CrewService crews;
    private final CurrentUser currentUser;

    public CrewController(CrewService crews, CurrentUser currentUser) {
        this.crews = crews;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<CrewView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return crews.views(sheetId);
    }

    /** Add a crew; a blank name or no lead is 400, a name already used 409, an unknown lead 404. */
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@PathVariable String sheetId, @RequestBody CrewRequest request, HttpSession session) {
        String user = currentUser.require(session);
        crews.add(sheetId, user, request.name(), request.leadId());
    }

    /** Add a member; the lead or a person already in the crew is 409, an unknown one 404. */
    @PostMapping("/{crewId}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(@PathVariable String sheetId, @PathVariable Long crewId,
            @RequestBody CrewMemberRequest request, HttpSession session) {
        String user = currentUser.require(session);
        crews.addMember(sheetId, user, crewId, request.personId());
    }
}
