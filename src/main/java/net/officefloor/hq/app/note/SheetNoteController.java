package net.officefloor.hq.app.note;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/notes")
@Validated
public class SheetNoteController {

    /** A note as the screen shows it: the sheet's today when added, who added it, its text. */
    public record NoteView(Long id, String date, String by, String text) {
        static NoteView of(SheetNote n) {
            return new NoteView(n.getId(), n.getAddedOn().toString(), n.getAddedBy(), n.getText());
        }
    }

    /** The add-note form: the text (blank is refused by the service). */
    public record NoteForm(@NotNull @Size(max = 1000) String text, @NotBlank @Size(max = 100) String by) {
    }

    private final SheetNoteService service;

    public SheetNoteController(SheetNoteService service) {
        this.service = service;
    }

    @GetMapping
    public List<NoteView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet.trim()).stream().map(NoteView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@PathVariable @NotBlank @Size(max = 100) String sheet, @Valid @RequestBody NoteForm body) {
        service.add(sheet.trim(), body.text(), body.by().trim());
    }
}
