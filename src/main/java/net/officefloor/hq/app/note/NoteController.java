package net.officefloor.hq.app.note;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.history.AsOf;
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
public class NoteController {

    public record NoteRequest(@NotBlank @Size(max = 200) String user, @NotBlank @Size(max = 2000) String text) {
    }

    public record NoteView(long id, LocalDate date, String user, String text) {
        static NoteView of(Note n) {
            return new NoteView(n.getId(), n.getAddedOn(), n.getAddedBy(), n.getText());
        }
    }

    private final NoteService service;
    private final AsOf asOf;

    public NoteController(NoteService service, AsOf asOf) {
        this.service = service;
        this.asOf = asOf;
    }

    /** The sheet's notes, newest first; under an as-of date, those added while its today was on or before it. */
    @GetMapping
    public List<NoteView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim(), asOf.date().orElse(null)).stream().map(NoteView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NoteView add(@PathVariable String sheetId, @Valid @RequestBody NoteRequest request) {
        return NoteView.of(service.add(sheetId.trim(), request.user().trim(), request.text()));
    }
}
