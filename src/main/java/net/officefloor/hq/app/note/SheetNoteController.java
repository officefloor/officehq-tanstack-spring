package net.officefloor.hq.app.note;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.history.AsOfFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/notes")
public class SheetNoteController {

    /** A note to add, by the signed-in user; blank is refused by the service. */
    public record NoteRequest(@NotBlank @Size(max = 200) String user, @Size(max = 2000) String text) {
    }

    /** A note on the sheet: the sheet's today when it was added, who added it, and its text. */
    public record NoteView(Long id, LocalDate addedOn, String user, String text) {

        static NoteView of(SheetNote n) {
            return new NoteView(n.getId(), n.getAddedOn(), n.getAddedBy(), n.getText());
        }
    }

    private final SheetNoteService service;

    public SheetNoteController(SheetNoteService service) {
        this.service = service;
    }

    @GetMapping
    public List<NoteView> list(@PathVariable String sheetId,
            @RequestHeader(name = AsOfFilter.HEADER, required = false) String asOf) {
        return service.list(sheetId.trim(), AsOfFilter.asOf(asOf)).stream().map(NoteView::of).toList();
    }

    @PostMapping
    public NoteView add(@PathVariable String sheetId, @Valid @RequestBody NoteRequest request) {
        return NoteView.of(service.add(sheetId.trim(), request.user().trim(), request.text()));
    }
}
