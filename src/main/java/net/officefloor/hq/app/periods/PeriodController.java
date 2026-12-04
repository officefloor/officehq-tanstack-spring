package net.officefloor.hq.app.periods;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's periods and add one. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/periods")
public class PeriodController {

    private final PeriodService periods;
    private final CurrentUser currentUser;
    private final AccessService access;

    public PeriodController(PeriodService periods, CurrentUser currentUser, AccessService access) {
        this.access = access;
        this.periods = periods;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<PeriodView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return periods.views(sheetId);
    }

    @PostMapping
    public PeriodView add(@PathVariable String sheetId, @Valid @RequestBody PeriodRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return periods.view(periods.add(sheetId, user, request.name(), request.from(), request.to(),
                request.cap()));
    }

    /** Generate one period per calendar month between two dates; a to-date before the from-date is 400. */
    @PostMapping("/generate")
    public PeriodGenerateResult generate(@PathVariable String sheetId, @RequestBody PeriodGenerateRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        // a generate button: a viewer's press, or any press on an archived sheet, goes through and
        // makes nothing
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new PeriodGenerateResult(0);
        }
        return new PeriodGenerateResult(periods.generate(sheetId, user, request.from(), request.to()));
    }

    /** Generate the twelve monthly periods of a fiscal year; a year that is not yyyy is 400. */
    @PostMapping("/generate-fy")
    public PeriodGenerateResult generateFiscalYear(@PathVariable String sheetId,
            @RequestBody PeriodGenerateFyRequest request, HttpSession session) {
        String user = currentUser.require(session);
        // a generate button: a viewer's press, or any press on an archived sheet, goes through and
        // makes nothing
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new PeriodGenerateResult(0);
        }
        return new PeriodGenerateResult(periods.generateFiscalYear(sheetId, user, request.year()));
    }

    /** Roll a fiscal year over, by a steward only (403); a bad year 400, a year with no periods 409. */
    @PostMapping("/rollover")
    public PeriodGenerateResult rollover(@PathVariable String sheetId,
            @RequestBody PeriodGenerateFyRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return new PeriodGenerateResult(periods.rollover(sheetId, user, request.year()));
    }

    /** Undo the last rollover, by the steward who made it on the same sheet-today; refused 403/409. */
    @PostMapping("/rollover/undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undoRollover(@PathVariable String sheetId, HttpSession session) {
        String user = currentUser.require(session);
        periods.undoRollover(sheetId, user);
    }

    /** Generate the four calendar quarters of a year; a year that is not yyyy is 400. */
    @PostMapping("/generate-quarters")
    public PeriodGenerateResult generateQuarters(@PathVariable String sheetId,
            @RequestBody PeriodGenerateQuartersRequest request, HttpSession session) {
        String user = currentUser.require(session);
        // a generate button: a viewer's press, or any press on an archived sheet, goes through and
        // makes nothing
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new PeriodGenerateResult(0);
        }
        return new PeriodGenerateResult(periods.generateQuarters(sheetId, user, request.year()));
    }

    /** Close a period, fixing its due-total; an unknown period is 404, one already closed 409. */
    @PostMapping("/{name}/close")
    public PeriodView close(@PathVariable String sheetId, @PathVariable String name, HttpSession session) {
        String user = currentUser.require(session);
        return periods.view(periods.close(sheetId, user, name));
    }

    /** Soft-close a period, fixing its figures; unknown 404, already closed or soft-closed 409. */
    @PostMapping("/{name}/soft-close")
    public PeriodView softClose(@PathVariable String sheetId, @PathVariable String name, HttpSession session) {
        String user = currentUser.require(session);
        return periods.view(periods.softClose(sheetId, user, name));
    }

    /** Reopen a closed period, by a steward only (403); unknown 404, not closed 409. */
    @PostMapping("/{name}/reopen")
    public PeriodView reopen(@PathVariable String sheetId, @PathVariable String name, HttpSession session) {
        String user = currentUser.require(session);
        return periods.view(periods.reopen(sheetId, user, name));
    }

    /** Lock a period so it cannot be reopened, by a steward only (403); unknown 404, already locked 409. */
    @PostMapping("/{name}/lock")
    public PeriodView lock(@PathVariable String sheetId, @PathVariable String name, HttpSession session) {
        String user = currentUser.require(session);
        return periods.view(periods.lock(sheetId, user, name, true));
    }

    /** Unlock a locked period, by a steward only (403); unknown 404, not locked 409. */
    @PostMapping("/{name}/unlock")
    public PeriodView unlock(@PathVariable String sheetId, @PathVariable String name, HttpSession session) {
        String user = currentUser.require(session);
        return periods.view(periods.lock(sheetId, user, name, false));
    }
}
