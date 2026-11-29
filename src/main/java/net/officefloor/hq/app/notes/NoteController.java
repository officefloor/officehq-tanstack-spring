package net.officefloor.hq.app.notes;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's notes: added from the screen, listed newest first. */
@RestController
@RequestMapping("/api/sheets/{sheet}/notes")
public class NoteController {

    /** A note as the screen shows it: the sheet's today when added (YYYY-MM-DD), who added it, its text. */
    public record NoteView(long id, String date, String user, String text) {
        static NoteView of(Note n) {
            return new NoteView(n.getId(), n.getAddedOn().toString(), n.getAddedBy(), n.getText());
        }
    }

    public record NoteForm(@NotBlank @Size(max = 1000) String text) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final NoteService service;

    public NoteController(NoteService service) {
        this.service = service;
    }

    @GetMapping
    public List<NoteView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return service.list(sheet).stream().map(NoteView::of).toList();
    }

    @PostMapping
    public NoteView add(@PathVariable @Pattern(regexp = ID) String sheet, @Valid @RequestBody NoteForm body,
                        HttpSession session) {
        String user = CurrentUser.require(session);
        return NoteView.of(service.add(sheet, user, body.text()));
    }
}
