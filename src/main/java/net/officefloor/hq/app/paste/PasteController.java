package net.officefloor.hq.app.paste;

import jakarta.servlet.http.HttpSession;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The paste box: an opened claim per pasted line, all or none. Signed-in only. */
@RestController
public class PasteController {

    private final PasteService paste;
    private final CurrentUser currentUser;

    public PasteController(PasteService paste, CurrentUser currentUser) {
        this.paste = paste;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/sheets/{sheetId}/paste-claims")
    public PasteResult paste(@PathVariable String sheetId, @RequestBody PasteRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return new PasteResult(paste.paste(sheetId, user, request.text()));
    }
}
