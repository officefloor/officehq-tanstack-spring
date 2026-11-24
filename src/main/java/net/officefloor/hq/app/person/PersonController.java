package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.history.AsOf;
import net.officefloor.hq.app.history.HistoryService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    public record PersonRequest(
            @NotBlank @Size(max = 200) String user,
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            Long version,
            LocalDate gradeFrom,
            @Min(0) @Max(36500) Integer terms,
            LocalDate termsFrom,
            @Size(max = 200) String contact,
            @Size(max = 1000) String tags) {
    }

    /** A retirement: the date the person is retired from; a null date is the sheet's today. */
    public record RetireRequest(@NotBlank @Size(max = 200) String user, LocalDate from) {
    }

    /** A hold from a date (null: the sheet's today) to an optional to-date (null: no end). */
    public record HoldRequest(@NotBlank @Size(max = 200) String user, LocalDate from, LocalDate to) {
    }

    /** A flag: a reason and the last day it is in force (null: the sheet's today). */
    public record FlagRequest(@NotBlank @Size(max = 200) String user, @Size(max = 1000) String reason, LocalDate until) {
    }

    /** An approver for the person: a user name (blank: none). */
    public record ApproverRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String approver) {
    }

    /** An alias to give the person. */
    public record AliasRequest(@NotBlank @Size(max = 200) String user, String alias) {
    }

    /** A merge of the person into another person on the sheet. */
    public record MergeRequest(@NotBlank @Size(max = 200) String user, @NotNull Long intoId) {
    }

    /** An undo of the last merge into the person. */
    public record MergeUndoRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A transfer of the person to another sheet, by its id. */
    public record TransferRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String toSheet) {
    }

    /** An undo of the transfer that brought the person to this sheet. */
    public record TransferUndoRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** A hold: {@code from} null is from the start, {@code to} null is no end. */
    public record MoveRequest(@NotBlank @Size(max = 200) String user, @NotBlank String direction) {
    }

    public record HoldView(LocalDate from, LocalDate to) {
    }

    /** A past retirement: from the date retired from to the day unretired. */
    public record PastRetirementView(LocalDate from, LocalDate to) {
    }

    /** An unretirement: who unretires the person (on the sheet's today). */
    public record UnretireRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** The person's own terms from a date (null terms: none of their own from then). */
    public record TermsView(LocalDate from, Integer terms) {
    }

    /** A grade the person holds from a date; a null {@code from} is from the start. */
    public record GradeView(LocalDate from, String grade) {
    }

    /** {@code grades} is every grade held, earliest first; {@code grade} is the grade in force on the sheet's today; {@code retiredFrom} is null while the person is not retired; {@code retired} is whether a date is set; {@code retiredNow} is whether the retirement date is reached on the sheet's today (the person's open claims not bound by a statement then count in no live total); {@code held} is whether the person has any hold; {@code holds} are their holds in the order made; {@code terms} is the person's own terms in days in force on the sheet's today, or null when they have none then; {@code startTerms} are their own terms from the beginning of time (null: none); {@code datedTerms} are their own terms recorded from later dates, earliest first; {@code contact} is the person's contact, or null when they have none; {@code origin} is the sheet the person was transferred from, or null when they were not transferred in; {@code pastRetirements} are the person's ended retirements, in the order they ended; {@code tags} are the person's tags, sorted; {@code snapshots} are the person's snapshot lines, oldest first (only in the list of the sheet's people, empty elsewhere). */
    public record PersonView(long id, String name, String grade, long version, boolean retired,
            LocalDate retiredFrom, boolean held, List<GradeView> grades, List<HoldView> holds, Integer terms,
            boolean retiredNow, String contact, List<String> aliases, boolean clashing, String origin,
            List<PastRetirementView> pastRetirements, List<String> tags, List<SnapshotView> snapshots,
            Integer startTerms, List<TermsView> datedTerms, String flag, String approver) {
        static PersonView of(Person p, LocalDate today) {
            return of(p, today, java.util.Set.of());
        }

        /** {@code clashing} is whether the person's name or an alias is used on another sheet of the tree. */
        static PersonView of(Person p, LocalDate today, java.util.Set<String> treeNames) {
            return of(p, today, treeNames, List.of());
        }

        static PersonView of(Person p, LocalDate today, java.util.Set<String> treeNames,
                List<SnapshotView> snapshots) {
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today), p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.isHeld(),
                    p.gradeHistory().stream().map(g -> new GradeView(g.getFromDate(), g.getGrade())).toList(),
                    p.getHolds().stream().map(h -> new HoldView(h.getFromDate(), h.getToDate())).toList(),
                    p.termsOn(today), p.retiredOn(today), p.getContact(), p.getAliases(),
                    PersonService.clashes(p, treeNames), p.getOriginSheet(),
                    p.getPastRetirements().stream()
                            .map(r -> new PastRetirementView(r.getFromDate(), r.getToDate())).toList(),
                    p.getTags() == null ? List.of() : List.of(p.getTags().split(",")), snapshots,
                    p.getTerms(),
                    p.datedTerms().stream().map(t -> new TermsView(t.getFromDate(), t.getTerms())).toList(),
                    p.flagOn(today), p.getApprover());
        }
    }

    /** A snapshot line: the day being left when the sheet's today changed, and the person's
     *  due-total on it (two decimals, or n/a). */
    public record SnapshotView(LocalDate day, String dueTotal) {
    }

    private final PersonService service;
    private final PersonMergeService merges;
    private final PersonTransferService transfers;
    private final AsOf asOf;
    private final HistoryService history;

    public PersonController(PersonService service, PersonMergeService merges, PersonTransferService transfers,
            AsOf asOf, HistoryService history) {
        this.transfers = transfers;
        this.merges = merges;
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's people, in list order. */
    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId) {
        String sheet = sheetId.trim();
        LocalDate day = asOf.date().orElse(null);
        java.util.Set<String> treeNames = service.treeNames(sheet, -1L);
        if (day != null) {
            // As of a day: the snapshot lines of the days left before it.
            java.util.Map<Long, List<SnapshotView>> lines = service.snapshots(sheet, day);
            return history.listAsOf(sheet, Person.class, day).stream()
                    .sorted(Person.LIST_ORDER)
                    .map(p -> PersonView.of(p, day, treeNames, lines.getOrDefault(p.getId(), List.of()))).toList();
        }
        LocalDate today = service.today(sheet);
        java.util.Map<Long, List<SnapshotView>> lines = service.snapshots(sheet, null);
        return service.list(sheet).stream()
                .map(p -> PersonView.of(p, today, treeNames, lines.getOrDefault(p.getId(), List.of()))).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonRequest request) {
        return PersonView.of(service.add(sheetId.trim(), request.user().trim(), request.name(), request.grade(), request.terms(), request.termsFrom(), request.contact(), request.tags()), service.today(sheetId.trim()),
                service.treeNames(sheetId.trim(), -1L));
    }

    @PutMapping("/{id}")
    public PersonView update(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody PersonRequest request) {
        return PersonView.of(service.update(sheetId.trim(), request.user().trim(), id, request.version(),
                request.name(), request.grade(), request.gradeFrom(), request.terms(), request.termsFrom(), request.contact(), request.tags()), service.today(sheetId.trim()),
                service.treeNames(sheetId.trim(), -1L));
    }

    /** A grade chosen on the person's row, with the version of the person the row was loaded at. */
    public record GradeRequest(@NotBlank @Size(max = 200) String user,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade, Long version) {
    }

    /** Give the person a grade from the sheet's today, saved exactly as the person form would. */
    @PostMapping("/{id}/grade")
    public PersonView grade(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody GradeRequest request) {
        return PersonView.of(service.setGrade(sheetId.trim(), request.user().trim(), id, request.version(),
                request.grade()), service.today(sheetId.trim()), service.treeNames(sheetId.trim(), -1L));
    }

    /** Give the person an alias. */
    @PostMapping("/{id}/aliases")
    public PersonView addAlias(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody AliasRequest request) {
        return PersonView.of(service.addAlias(sheetId.trim(), request.user().trim(), id, request.alias()),
                service.today(sheetId.trim()), service.treeNames(sheetId.trim(), -1L));
    }

    /** Move the person up or down the list, swapping them with the one above or below. */
    @PostMapping("/{id}/move")
    public PersonView move(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody MoveRequest request) {
        return PersonView.of(service.move(sheetId.trim(), request.user().trim(), id, request.direction()),
                service.today(sheetId.trim()));
    }

    /** Retire the person from a date (the sheet's today when none is given). */
    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody RetireRequest request) {
        return PersonView.of(service.retire(sheetId.trim(), request.user().trim(), id, request.from()), service.today(sheetId.trim()));
    }

    /** Unretire the person on the sheet's today, keeping the retirement as a past one. */
    @PostMapping("/{id}/unretire")
    public PersonView unretire(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody UnretireRequest request) {
        return PersonView.of(service.unretire(sheetId.trim(), request.user().trim(), id), service.today(sheetId.trim()));
    }

    /** Put the person on hold from a date (the sheet's today when none is given) to an optional to-date. */
    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody HoldRequest request) {
        return PersonView.of(service.hold(sheetId.trim(), request.user().trim(), id, request.from(), request.to()), service.today(sheetId.trim()));
    }

    /** A steward flags the person with a reason until a date: while in force, only a steward may
     *  open the person's claims. */
    @PostMapping("/{id}/flag")
    public PersonView flag(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody FlagRequest request) {
        return PersonView.of(service.flag(sheetId.trim(), request.user().trim(), id, request.reason(), request.until()),
                service.today(sheetId.trim()));
    }

    /** Set the person's approver: that user may approve or reject the person's PENDING claims. */
    @PostMapping("/{id}/approver")
    public PersonView approver(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ApproverRequest request) {
        return PersonView.of(service.setApprover(sheetId.trim(), request.user().trim(), id, request.approver()),
                service.today(sheetId.trim()));
    }

    /** Merge the person into another: they leave the sheet, the other takes their claims and more. */
    @PostMapping("/{id}/merge")
    public PersonView merge(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody MergeRequest request) {
        return PersonView.of(merges.merge(sheetId.trim(), request.user().trim(), id, request.intoId()),
                service.today(sheetId.trim()));
    }

    /** Undo the last merge into the person: the merged person is back with their claims and aliases. */
    @PostMapping("/{id}/merge-undo")
    public PersonView mergeUndo(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody MergeUndoRequest request) {
        return PersonView.of(merges.undo(sheetId.trim(), request.user().trim(), id),
                service.today(sheetId.trim()));
    }

    /** Transfer the person to another sheet: they leave this sheet and arrive on the other. */
    @PostMapping("/{id}/transfer")
    public PersonView transfer(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody TransferRequest request) {
        String target = request.toSheet() == null ? "" : request.toSheet().trim();
        return PersonView.of(transfers.transfer(sheetId.trim(), request.user().trim(), id, target),
                service.today(target));
    }

    /** Undo the transfer that brought the person to this sheet: they go back to the sheet they came from. */
    @PostMapping("/{id}/transfer-undo")
    public PersonView transferUndo(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody TransferUndoRequest request) {
        Person back = transfers.undo(sheetId.trim(), request.user().trim(), id);
        return PersonView.of(back, service.today(back.getSheetId()));
    }

    /** A save racing another save of the same person lost: refused as a stale edit. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
    public void stale() {
    }

    /** A concurrent save that hit the unique-name index is refused like any other duplicate. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
