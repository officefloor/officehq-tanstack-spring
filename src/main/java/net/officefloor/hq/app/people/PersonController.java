package net.officefloor.hq.app.people;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** List, add, edit, retire, hold, watch, alias and name patrons of the people on a sheet. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    private final PersonService people;
    private final CurrentUser currentUser;
    private final AccessService access;
    private final MergeService merges;
    private final TransferService transfers;
    private final ImportPeopleService imports;

    public PersonController(PersonService people, CurrentUser currentUser, AccessService access,
            MergeService merges, TransferService transfers, ImportPeopleService imports) {
        this.imports = imports;
        this.transfers = transfers;
        this.merges = merges;
        this.access = access;
        this.people = people;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId, HttpSession session) {
        String user = currentUser.require(session);
        Map<Long, List<String>> patrons = people.patronNames(sheetId);
        Set<Long> watched = people.watchedBy(sheetId, user);
        Map<Long, List<String>> aliases = people.aliasNames(sheetId);
        Map<Long, List<PersonView.PatronShareView>> shares = people.patronShares(sheetId);
        LocalDate today = people.today(sheetId);
        Set<Long> clashing = people.clashing(sheetId);
        Long me = people.findByNameOrAlias(sheetId, user).map(Person::getId).orElse(null);
        return people.list(sheetId).stream()
                .map(p -> PersonView.of(p, today, patrons.getOrDefault(p.getId(), List.of()),
                        watched.contains(p.getId()), aliases.getOrDefault(p.getId(), List.of()),
                        shares.getOrDefault(p.getId(), List.of()), clashing.contains(p.getId()),
                        p.getId().equals(me)))
                .toList();
    }

    @PostMapping
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.add(sheetId, user, request.name(), request.grade(), request.termsValue(),
                request.termsFrom(), request.contactValue(), request.tagsValue()));
    }

    /**
     * The import box: a person per pasted line of name,grade,terms,contact, all or none. A line
     * naming a person on the sheet (by name or alias) updates them as the person form's edit would;
     * any other adds a person as the form would. Any line the form would refuse, or a name, person or
     * contact repeated within the import, refuses it all and changes nothing.
     */
    @PostMapping("/import")
    public ImportPeopleResult importPeople(@PathVariable String sheetId, @RequestBody ImportPeopleRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        return imports.importPeople(sheetId, user, request.text());
    }

    @PutMapping("/{personId}")
    public PersonView update(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PersonRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.update(sheetId, user, personId, request.version(),
                request.name(), request.grade(), request.gradeFrom(), request.termsValue(), request.termsFrom(),
                request.contactValue(),
                request.tagsValue()));
    }

    /**
     * The row's grade select: record the grade from the sheet's today exactly as the person form
     * would, refused as its save would be (a version no longer current: 412).
     */
    @PostMapping("/{personId}/grade")
    public PersonView inlineGrade(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody InlineGradeRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.inlineGrade(sheetId, user, personId, request.version(), request.grade()));
    }

    @PostMapping("/{personId}/retire")
    public PersonView retire(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody RetireRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.retire(sheetId, user, personId, request.date()));
    }

    /** Unretire a retired person on the sheet's today; anyone not retired is refused (422). */
    @PostMapping("/{personId}/unretire")
    public PersonView unretire(@PathVariable String sheetId, @PathVariable long personId, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.unretire(sheetId, user, personId));
    }

    /**
     * Swap the person with the one above or below them in the list ({@code up} or {@code down}):
     * the top person moving up, or the bottom one down, is refused (409).
     */
    @PostMapping("/{personId}/move")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void move(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody MoveRequest request, HttpSession session) {
        String user = currentUser.require(session);
        people.move(sheetId, user, personId, request.direction());
    }

    /** Add a hold on the person from a date (blank: the sheet's today) to an optional to-date. */
    @PostMapping("/{personId}/hold")
    public PersonView hold(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody HoldRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.hold(sheetId, user, personId, request.from(), request.to()));
    }

    /**
     * A steward flags the person with a reason until a date (blank: the sheet's today). Not a
     * steward: 403; a blank reason or a bad date: 400.
     */
    @PostMapping("/{personId}/flag")
    public PersonView flag(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody FlagRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.flag(sheetId, user, personId, request.reason(), request.until()));
    }

    /**
     * Names the user who may approve or reject the person's PENDING claims (blank: none). A name
     * with spaces: 400.
     */
    @PostMapping("/{personId}/approver")
    public PersonView setApprover(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody ApproverRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.setApprover(sheetId, user, personId, request.user()));
    }

    /**
     * Name another person on the sheet as the person's patron. Naming themselves, someone not on
     * the sheet, or someone already their patron is refused (409).
     */
    @PostMapping("/{personId}/patrons")
    public PersonView addPatron(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody PatronRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.addPatron(sheetId, user, personId, request.patronId()));
    }

    /** Give the person an alias: a blank one (400), or one equal to any name or alias on the sheet (409), is refused. */
    @PostMapping("/{personId}/aliases")
    public PersonView addAlias(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody AliasRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.addAlias(sheetId, user, personId, request.alias()));
    }

    /**
     * A steward merges the person into another on the sheet: the person leaves the list and the
     * other, as it stands after, is returned. Not a steward: 403; the same person: 409; either
     * retired: 422.
     */
    @PostMapping("/{personId}/merge")
    public PersonView merge(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody MergeRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, merges.merge(sheetId, user, personId, request.intoId()));
    }

    /**
     * Whoever made the last merge into the person undoes it, on the sheet-today it was made: the
     * merged person is back at the end of the list. Not a steward, or someone else: 403; no merge to
     * undo, or a later day: 409.
     */
    @PostMapping("/{personId}/merge-undo")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void mergeUndo(@PathVariable String sheetId, @PathVariable long personId, HttpSession session) {
        String user = currentUser.require(session);
        merges.undo(sheetId, user, personId);
    }

    /**
     * A steward transfers the person to another sheet (by id): they leave this sheet's list. Not a
     * steward: 403; no sheet given: 400; this sheet's own id, or a name, alias or contact already on
     * the other sheet: 409; retired: 422.
     */
    @PostMapping("/{personId}/transfer")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void transfer(@PathVariable String sheetId, @PathVariable long personId,
            @RequestBody TransferRequest request, HttpSession session) {
        String user = currentUser.require(session);
        transfers.transfer(sheetId, user, personId, request.toSheet());
    }

    /**
     * A steward undoes the transfer that brought the person here, on the sheet-today they arrived:
     * they go back to the sheet they came from. Not a steward: 403; not arrived by transfer, or on
     * another day: 409.
     */
    @PostMapping("/{personId}/transfer-undo")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void transferUndo(@PathVariable String sheetId, @PathVariable long personId, HttpSession session) {
        String user = currentUser.require(session);
        transfers.undo(sheetId, user, personId);
    }

    /** Start or stop watching the person as the signed-in user. */
    @PostMapping("/{personId}/watch")
    public PersonView watch(@PathVariable String sheetId, @PathVariable long personId,
            @Valid @RequestBody WatchRequest request, HttpSession session) {
        String user = currentUser.require(session);
        return view(sheetId, user, people.watch(sheetId, user, personId, request.on()));
    }

    /**
     * Give the selected people a grade from a date (blank: the sheet's today), each in list order
     * exactly as the person form would: how many were changed. A from-date that is not yyyy-mm-dd
     * is refused (400) and nothing changes.
     */
    @PostMapping("/bulk-grade")
    public BulkGradeResult bulkGrade(@PathVariable String sheetId, @Valid @RequestBody BulkGradeRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        // a bulk button: a viewer's press, or any press on an archived sheet, goes through with
        // every selected person refused and nothing changed
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new BulkGradeResult(0);
        }
        return new BulkGradeResult(people.bulkGrade(sheetId, user, request.personIds(), request.grade(),
                request.from()));
    }

    /**
     * Retire the selected people from a date (blank: the sheet's today), each in list order exactly
     * as the row's retire would: how many were retired. A date that is not yyyy-mm-dd is refused
     * (400) and nothing changes.
     */
    @PostMapping("/bulk-retire")
    public BulkRetireResult bulkRetire(@PathVariable String sheetId, @Valid @RequestBody BulkRetireRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        // a bulk button: a viewer's press, or any press on an archived sheet, goes through with
        // every selected person refused and nothing changed
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new BulkRetireResult(0);
        }
        return new BulkRetireResult(people.bulkRetire(sheetId, user, request.personIds(), request.date()));
    }

    /**
     * Hold the selected people from a date (blank: the sheet's today) to an optional to-date, each
     * in list order exactly as the row's hold would: how many were held. A date that is not
     * yyyy-mm-dd, or a to-date before the from-date, is refused (400) and nothing changes.
     */
    @PostMapping("/bulk-hold")
    public BulkHoldResult bulkHold(@PathVariable String sheetId, @Valid @RequestBody BulkHoldRequest request,
            HttpSession session) {
        String user = currentUser.require(session);
        // a bulk button: a viewer's press, or any press on an archived sheet, goes through with
        // every selected person refused and nothing changed
        if (access.isViewer(sheetId, user) || access.isArchived(sheetId)) {
            return new BulkHoldResult(0);
        }
        return new BulkHoldResult(people.bulkHold(sheetId, user, request.personIds(), request.from(), request.to()));
    }

    private PersonView view(String sheetId, String user, Person person) {
        return PersonView.of(person, people.today(sheetId),
                people.patronNames(sheetId).getOrDefault(person.getId(), List.of()),
                people.watchedBy(sheetId, user).contains(person.getId()),
                people.aliasNames(sheetId).getOrDefault(person.getId(), List.of()),
                people.patronShares(sheetId).getOrDefault(person.getId(), List.of()),
                people.clashing(sheetId).contains(person.getId()),
                people.findByNameOrAlias(sheetId, user).map(Person::getId).filter(person.getId()::equals).isPresent());
    }
}
