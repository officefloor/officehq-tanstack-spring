package net.officefloor.hq.app.note;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/notes")
public class SheetNoteController {

    public record NoteRequest(@NotBlank @Size(max = 2000) String text, @NotBlank @Size(max = 200) String user) {
    }

    public record NoteView(long id, String text, String by, LocalDate on) {
        static NoteView of(SheetNote n) {
            return new NoteView(n.getId(), n.getText(), n.getAddedBy(), n.getAddedOn());
        }
    }

    private final SheetNoteService service;
    private final AccessService access;

    public SheetNoteController(SheetNoteService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's notes, newest first. */
    @GetMapping
    public List<NoteView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(NoteView::of).toList();
    }

    /** Add a note to the sheet. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NoteView add(@PathVariable String sheetId, @Valid @RequestBody NoteRequest request) {
        access.requireEditor(sheetId, request.user());
        return NoteView.of(service.add(sheetId, request.text(), request.user()));
    }
}
