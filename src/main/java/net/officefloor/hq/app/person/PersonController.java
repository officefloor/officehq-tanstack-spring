package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /** A person as entered on the form: a name (not blank) and a grade, one of A, B or C. */
    public record PersonRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String terms,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String termsFrom,
            @Size(max = 200) String contact,
            @Size(max = 1000) String tags) {

        Integer termsValue() {
            return parseTerms(terms);
        }

        /** The date the terms are recorded from; null (blank) from the beginning of time. */
        LocalDate termsFromValue() {
            return parseDate(termsFrom);
        }
    }

    /** An editor's save: the person as entered, and the version of the person the editor loaded. */
    public record PersonUpdateRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String gradeFrom,
            @Pattern(regexp = "\\s*(\\d{1,5})?\\s*") String terms,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String termsFrom,
            @Size(max = 200) String contact,
            @NotNull Long version,
            @Size(max = 1000) String tags) {

        /** The date the terms are recorded from; null (blank) from the beginning of time. */
        LocalDate termsFromValue() {
            return parseDate(termsFrom);
        }

        /** The person's own terms in days; null (blank) for none. */
        Integer termsValue() {
            return parseTerms(terms);
        }

        /** The date the grade is recorded from; null (blank) takes the sheet's today. */
        LocalDate gradeFromValue() {
            return parseDate(gradeFrom);
        }
    }

    /** A grade chosen on the person's row: recorded from the sheet's today, as the person form would. */
    public record InlineGradeRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade) {
    }

    /** A retirement: the date retired from (YYYY-MM-DD; blank takes the sheet's today). */
    public record RetireRequest(
            @NotBlank @Size(max = 200) String user,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String date) {

        LocalDate dateValue() {
            return parseDate(date);
        }
    }

    /** Terms in days as entered; null when blank. */
    static Integer parseTerms(String terms) {
        return terms == null || terms.isBlank() ? null : Integer.valueOf(terms.trim());
    }

    /** A date as entered (YYYY-MM-DD); null when blank. */
    static LocalDate parseDate(String date) {
        if (date == null || date.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(date.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a date: " + date);
        }
    }

    /** A hold from a date (YYYY-MM-DD; blank: the sheet's today) to an optional to-date (blank: open-ended). */
    public record HoldRequest(@NotBlank @Size(max = 200) String user,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String to) {

        LocalDate fromValue() {
            return parseDate(from);
        }

        LocalDate toValue() {
            return parseDate(to);
        }
    }

    /** A flag: a reason (blank is refused) and the date it is in force until (YYYY-MM-DD, inclusive). */
    public record FlagRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String reason,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String until) {

        LocalDate untilValue() {
            return parseDate(until);
        }
    }

    /** The person's approver: a user name (blank names none). */
    public record ApproverRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String approver) {
    }

    /** A hold from a date (null: from the beginning of time) to a to-date (null: open-ended). */
    public record HoldView(String from, String to) {
        static HoldView of(PersonHold h) {
            return new HoldView(h.getFrom() == null ? null : h.getFrom().toString(),
                    h.getTo() == null ? null : h.getTo().toString());
        }
    }

    /** A watch toggle: the signed-in user starts or stops watching the person. */
    /** An unretire: on the sheet's today. */
    public record UnretireRequest(@NotBlank @Size(max = 200) String user) {
    }

    public record WatchRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** An alias to add: another name the person is known by (blank is refused). */
    public record AliasRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 200) String alias) {
    }

    /** A move up or down the list: `direction` is up or down. */
    public record MoveRequest(@NotBlank @Size(max = 200) String user, @NotNull @Pattern(regexp = "up|down") String direction) {
    }

    /** A merge: the id of the other person on the sheet the person is merged into. */
    public record MergeRequest(@NotBlank @Size(max = 200) String user, @NotNull Long intoId) {
    }

    /** A transfer: the id of the other sheet the person is transferred to. */
    public record TransferRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 200) String toSheetId) {
    }

    /** An undo of the last merge into a person. */
    public record MergeUndoRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** An undo of the transfer that brought a person here. */
    public record TransferUndoRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A patron to add: the id of another person on the sheet. */
    public record PatronRequest(@NotBlank @Size(max = 200) String user, @NotNull Long patronId) {
    }

    /** A grade the person holds from a date (YYYY-MM-DD; null from the beginning of time). */
    public record GradeView(String from, String grade) {
        static GradeView of(PersonGrade g) {
            return new GradeView(g.getFrom() == null ? null : g.getFrom().toString(), g.getGrade());
        }
    }

    /** A past retirement: from its from-date to the day the person was unretired (YYYY-MM-DD). */
    public record RetirementView(String from, String to) {
        static RetirementView of(PersonRetirement r) {
            return new RetirementView(r.getFrom().toString(), r.getTo().toString());
        }
    }

    /** A person; `grade` is the one in force on the sheet's today, `grades` every grade they hold
     *  by from-date. `retiredFrom` (YYYY-MM-DD) is null when not retired, and set means retired.
     *  `patrons` are the ids of the people they have named as patrons; `watchers` the users watching
     *  them, in the order they started watching. `origin` is the sheet they were transferred from (null
     *  when not transferred in). */
    public record PersonView(Long id, String name, String grade, Integer terms, String contact, List<GradeView> grades, long version, boolean retired,
            String retiredFrom, boolean held, List<HoldView> holds, List<Long> patrons, List<String> watchers,
            List<String> aliases, boolean clashing, String origin, List<RetirementView> retirements,
            List<String> tags, List<String> snapshots, String flag, String approver) {
        static PersonView of(Person person, LocalDate today, List<Long> patrons, List<String> watchers, boolean clashing,
                List<String> snapshots) {
            return new PersonView(person.getId(), person.getName(), person.gradeOn(today), person.termsOn(today), person.getContact(),
                    person.getGrades().stream().map(GradeView::of).toList(), person.getVersion(),
                    person.isRetired(), person.getRetiredFrom() == null ? null : person.getRetiredFrom().toString(),
                    person.isHeld(), person.getHolds().stream().map(HoldView::of).toList(), patrons, watchers,
                    person.getAliases(), clashing, person.getOriginSheet(),
                    person.getPastRetirements().stream().map(RetirementView::of).toList(), person.getTags(), snapshots,
                    person.flagOn(today), person.getApprover());
        }
    }

    /** A grade given to the selected people together, from a date (YYYY-MM-DD; blank takes the sheet's today). */
    public record BulkGradeRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull List<@NotNull Long> ids,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from) {

        LocalDate fromValue() {
            return parseDate(from);
        }
    }

    /** The selected people retired together, from a date (YYYY-MM-DD; blank takes the sheet's today). */
    public record BulkRetireRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull List<@NotNull Long> ids,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String date) {

        LocalDate dateValue() {
            return parseDate(date);
        }
    }

    /** The selected people held together, from a date (YYYY-MM-DD; blank takes the sheet's today) to an
     *  optional to-date (blank: open-ended). */
    public record BulkHoldRequest(
            @NotBlank @Size(max = 200) String user,
            @NotNull List<@NotNull Long> ids,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String from,
            @Pattern(regexp = "\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*") String to) {

        LocalDate fromValue() {
            return parseDate(from);
        }

        LocalDate toValue() {
            return parseDate(to);
        }
    }

    private final PersonService service;
    private final PersonBulkService bulk;
    private final SheetService sheets;
    private final PersonMergeService merges;
    private final PersonTransferService transfers;

    public PersonController(PersonService service, PersonBulkService bulk, SheetService sheets,
            PersonMergeService merges, PersonTransferService transfers) {
        this.transfers = transfers;
        this.merges = merges;
        this.service = service;
        this.bulk = bulk;
        this.sheets = sheets;
    }

    /** Give the selected people a grade from a date, in list order; reports how many were changed and how many refused. */
    @PostMapping("/bulk-grade")
    public PersonBulkService.BulkGradeResult bulkGrade(@PathVariable String sheetId,
            @Valid @RequestBody BulkGradeRequest request) {
        return bulk.grade(sheetId.trim(), request.user(), request.ids(), request.grade(), request.fromValue());
    }

    /** Retire the selected people from a date, in list order; reports how many were retired and how many refused. */
    @PostMapping("/bulk-retire")
    public PersonBulkService.BulkRetireResult bulkRetire(@PathVariable String sheetId,
            @Valid @RequestBody BulkRetireRequest request) {
        return bulk.retire(sheetId.trim(), request.user(), request.ids(), request.dateValue());
    }

    /** Hold the selected people from a date to an optional to-date, in list order; reports how many were held and how many refused. */
    @PostMapping("/bulk-hold")
    public PersonBulkService.BulkHoldResult bulkHold(@PathVariable String sheetId,
            @Valid @RequestBody BulkHoldRequest request) {
        return bulk.hold(sheetId.trim(), request.user(), request.ids(), request.fromValue(), request.toValue());
    }

    /** Two snapshot dates compared (YYYY-MM-DD; a blank `to` compares with now): a line per person in list order. */
    @GetMapping("/snapshot-compare")
    public List<String> compareSnapshots(@PathVariable String sheetId,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String from,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String to) {
        String sheet = sheetId.trim();
        LocalDate fromDay = parseDate(from);
        return service.compareSnapshots(sheet, fromDay == null ? sheets.today(sheet) : fromDay, parseDate(to));
    }

    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId) {
        String sheet = sheetId.trim();
        List<Person> people = service.list(sheet);
        Map<Long, List<Long>> patrons = service.patrons(sheet);
        Map<Long, List<String>> watchers = service.watchers(sheet);
        LocalDate today = sheets.today(sheet);
        java.util.Set<Long> clashing = service.clashing(sheet);
        Map<Long, List<String>> snapshots = service.snapshotLines(sheet);
        return people.stream().map(p -> PersonView.of(p, today, patrons.getOrDefault(p.getId(), List.of()),
                watchers.getOrDefault(p.getId(), List.of()), clashing.contains(p.getId()),
                snapshots.getOrDefault(p.getId(), List.of()))).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonRequest request) {
        return view(sheetId, service.add(sheetId.trim(), request.user(), request.name(), request.grade(),
                request.termsValue(), request.termsFromValue(), request.contact(), request.tags()));
    }

    @PutMapping("/{id}")
    public PersonView update(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody PersonUpdateRequest request) {
        return view(sheetId, service.update(sheetId.trim(), request.user(), id, request.version(),
                request.name(), request.grade(), request.gradeFromValue(),
                request.terms() != null, request.termsValue(), request.termsFromValue(), request.contact(), request.tags()));
    }

    /** Save the grade chosen on the person's row, from the sheet's today, as their editor's save would. */
    @PostMapping("/{id}/grade")
    public PersonView grade(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody InlineGradeRequest request) {
        return view(sheetId, service.regrade(sheetId.trim(), request.user(), id, request.grade()));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody RetireRequest request) {
        return view(sheetId, service.retire(sheetId.trim(), request.user(), id, request.dateValue()));
    }

    /** Unretire the person on the sheet's today. */
    @PostMapping("/{id}/unretire")
    public PersonView unretire(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody UnretireRequest request) {
        return view(sheetId, service.unretire(sheetId.trim(), request.user(), id));
    }

    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody HoldRequest request) {
        return view(sheetId, service.hold(sheetId.trim(), request.user(), id, request.fromValue(), request.toValue()));
    }

    /** Flag the person with a reason until a date: a steward only. */
    @PostMapping("/{id}/flag")
    public PersonView flag(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody FlagRequest request) {
        return view(sheetId, service.flag(sheetId.trim(), request.user(), id, request.reason(), request.untilValue()));
    }

    /** Name the person's approver: they may approve or reject the person's PENDING claims. */
    @PostMapping("/{id}/approver")
    public PersonView approver(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody ApproverRequest request) {
        return view(sheetId, service.setApprover(sheetId.trim(), request.user(), id, request.approver()));
    }

    @PostMapping("/{id}/patrons")
    public PersonView addPatron(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody PatronRequest request) {
        return view(sheetId, service.addPatron(sheetId.trim(), request.user(), id, request.patronId()));
    }

    @PostMapping("/{id}/aliases")
    public PersonView addAlias(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody AliasRequest request) {
        return view(sheetId, service.addAlias(sheetId.trim(), request.user(), id, request.alias()));
    }

    /** Merge the person into another; returns the person merged into. */
    @PostMapping("/{id}/merge")
    public PersonView merge(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody MergeRequest request) {
        return view(sheetId, merges.merge(sheetId.trim(), request.user(), id, request.intoId()));
    }

    /** Undo the last merge into the person, on the day it was made: the merged person is back. */
    @PostMapping("/{id}/merge-undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mergeUndo(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody MergeUndoRequest request) {
        merges.undo(sheetId.trim(), request.user(), id);
    }

    /** Transfer the person to another sheet: they leave this one. */
    @PostMapping("/{id}/transfer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transfer(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody TransferRequest request) {
        transfers.transfer(sheetId.trim(), request.user(), id, request.toSheetId());
    }

    /** Undo the transfer that brought the person here, on the day they arrived: they go back. */
    @PostMapping("/{id}/transfer-undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transferUndo(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody TransferUndoRequest request) {
        transfers.undo(sheetId.trim(), request.user(), id);
    }

    /** Swap the person with the one above or below them in the list. */
    @PostMapping("/{id}/move")
    public PersonView move(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody MoveRequest request) {
        return view(sheetId, service.move(sheetId.trim(), request.user(), id, "up".equals(request.direction())));
    }

    @PostMapping("/{id}/watch")
    public PersonView watch(@PathVariable String sheetId, @PathVariable Long id,
            @Valid @RequestBody WatchRequest request) {
        return view(sheetId, service.toggleWatch(sheetId.trim(), request.user(), id));
    }

    private PersonView view(String sheetId, Person person) {
        String sheet = sheetId.trim();
        return PersonView.of(person, sheets.today(sheet), service.patrons(sheet).getOrDefault(person.getId(), List.of()),
                service.watchersOf(person.getId()), service.clashing(sheet).contains(person.getId()),
                service.snapshotLinesOf(person.getId()));
    }

    /** Two saves of the same person raced, and this one lost: as if it had seen the newer version. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
    public void changedMeanwhile() {
    }
}
