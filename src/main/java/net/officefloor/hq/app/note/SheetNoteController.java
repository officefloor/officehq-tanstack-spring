package net.officefloor.hq.app.note;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.asof.AsOfFilter;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/notes")
@Validated
public class SheetNoteController {

    /** Who adds the note, and its text. */
    public record NoteRequest(@NotBlank @Size(max = 100) String user, @Size(max = 1000) String text) {
    }

    private final SheetNoteService service;

    public SheetNoteController(SheetNoteService service) {
        this.service = service;
    }

    /** The sheet's notes, newest first; as of a date, those added while the sheet's today was on or before it. */
    @GetMapping
    public List<SheetNoteService.NoteView> list(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestHeader(name = AsOfFilter.HEADER, required = false) String asOf) {
        LocalDate date = asOf == null || asOf.isBlank() ? null : LocalDate.parse(asOf.strip());
        return service.list(sheet, date);
    }

    /** Adds a note to the sheet; the notes as they now stand are returned. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<SheetNoteService.NoteView> add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid NoteRequest request) {
        service.add(sheet, request.user(), request.text());
        return service.list(sheet, null);
    }
}
