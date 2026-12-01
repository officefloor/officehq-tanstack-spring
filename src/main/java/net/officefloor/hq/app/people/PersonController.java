package net.officefloor.hq.app.people;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List, add, edit, retire and hold the people on a sheet. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    private final PersonService people;
    private final CurrentUser currentUser;

    public PersonController(PersonService people, CurrentUser currentUser) {
        this.people = people;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return people.list(sheetId).stream().map(PersonView::of).toList();
    }

    @PostMapping
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return PersonView.of(people.add(sheetId, user, request.name(), request.grade()));
    }

    @PutMapping("/{personId}")
    public PersonView update(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PersonRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return PersonView.of(people.update(sheetId, user, personId, request.version(),
                request.name(), request.grade()));
    }

    @PostMapping("/{personId}/retire")
    public PersonView retire(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody RetireRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return PersonView.of(people.retire(sheetId, user, personId, request.date()));
    }

    /** Put the person on hold, or take them off it; asking for the state they are in is 409. */
    @PostMapping("/{personId}/hold")
    public PersonView hold(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody HoldRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return PersonView.of(people.hold(sheetId, user, personId, request.held()));
    }
}
