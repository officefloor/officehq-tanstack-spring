package net.officefloor.hq.app.notes;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's notes and add one. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/notes")
public class NoteController {

    private final NoteService notes;
    private final CurrentUser currentUser;

    public NoteController(NoteService notes, CurrentUser currentUser) {
        this.notes = notes;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<NoteView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return notes.views(sheetId);
    }

    /** Add a note; a blank one is 400. */
    @PostMapping
    public NoteView add(@PathVariable String sheetId, @RequestBody NoteRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return NoteView.of(notes.add(sheetId, user, request.text()));
    }
}
