package net.officefloor.hq.app.note;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's notes: list them (newest first), and add one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/notes")
public class NoteController {

    public record NoteForm(@NotBlank @Size(max = 1000) String text, @NotBlank @Size(max = 100) String user) {}

    public record NoteView(Long id, LocalDate addedOn, String addedBy, String text) {
        static NoteView of(Note n) {
            return new NoteView(n.getId(), n.getAddedOn(), n.getAddedBy(), n.getText());
        }
    }

    private final NoteService service;
    private final RoleService roles;

    public NoteController(NoteService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @GetMapping
    public List<NoteView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(NoteView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NoteView add(@PathVariable String sheetId, @Valid @RequestBody NoteForm form) {
        roles.requireEditor(sheetId, form.user());
        return NoteView.of(service.add(sheetId, form.user(), form.text()));
    }
}
