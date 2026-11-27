package net.officefloor.hq.app.person;

import net.officefloor.hq.app.grade.GradeService;
import net.officefloor.hq.app.access.AccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /**
     * A person's fields as the form sends them. The name is stored without surrounding spaces; a blank one is
     * refused. On an edit, {@code version} is the version of the person the editor loaded: a save made after
     * someone else saved the person is refused. {@code gradeFrom} is the date an edit records the grade from
     * (blank: the sheet's today); a person's first grade applies from the beginning of time. {@code termsFrom}
     * is the date an edit records the terms from (blank: from the beginning of time).
     */
    public record PersonRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = GradeService.CODE) String grade,
            LocalDate gradeFrom,
            @Min(0) @Max(36500) Integer terms,
            LocalDate termsFrom,
            @Size(max = 200) String contact,
            @Size(max = 2000) String tags,
            @NotBlank @Size(max = 200) String user,
            Long version) {
    }

    /** Retire a person from a date; a missing date takes the sheet's today. */
    public record RetireRequest(LocalDate date, @NotBlank @Size(max = 200) String user) {
    }

    /** Put the person on hold from {@code from} (missing: the sheet's today) to {@code to} (missing: open-ended). */
    public record HoldRequest(LocalDate from, LocalDate to, @NotBlank @Size(max = 200) String user) {
    }

    /** A steward flags the person with a reason (blank: refused) until a date (missing: the sheet's today). */
    public record FlagRequest(@Size(max = 200) String reason, LocalDate until, @NotBlank @Size(max = 200) String user) {
    }

    /** Name the user who may approve the person's PENDING claims as a steward may (blank: none). */
    public record ApproverRequest(@Size(max = 200) String approver, @NotBlank @Size(max = 200) String user) {
    }

    /** A hold on a person, both dates inclusive ({@code to} null: open-ended). */
    public record HoldView(LocalDate from, LocalDate to) {
    }

    /** Name another person on the sheet (by id) as the person's patron. */
    public record PatronRequest(@NotNull Long patronId, @NotBlank @Size(max = 200) String user) {
    }

    /** An alias to give the person; a blank one is refused. */
    public record AliasRequest(@Size(max = 200) String alias, @NotBlank @Size(max = 200) String user) {
    }

    /** Merge the person into another person on the sheet (by id). */
    public record MergeRequest(@NotNull Long intoId, @NotBlank @Size(max = 200) String user) {
    }

    /** Transfer the person to another sheet (by id). */
    public record TransferRequest(@Size(max = 200) String toSheet, @NotBlank @Size(max = 200) String user) {
    }

    /** A grade to record for the person from the sheet's today, from the row's grade select. */
    public record GradeRequest(@NotNull @Pattern(regexp = GradeService.CODE) String grade,
            @NotBlank @Size(max = 200) String user) {
    }

    /** Who asks, for an action that takes nothing else. */
    public record UserRequest(@NotBlank @Size(max = 200) String user) {
    }

    /** Move the person one place {@code up} or {@code down} the list. */
    public record MoveRequest(@NotNull @Pattern(regexp = "up|down") String direction,
            @NotBlank @Size(max = 200) String user) {
    }

    /** Start ({@code on}) or stop watching the person as the signed-in user. */
    public record WatchRequest(boolean on, @NotBlank @Size(max = 200) String user) {
    }

    /** {@code grade} and {@code terms} are the ones in force on the sheet's today; {@code ownTerms} are the terms recorded from the beginning of time and {@code termsHistory} those recorded since; {@code origin} is the sheet a transferred person came from (else null); {@code retiredFrom} is the date the person is retired from, or null when not retired. */
    public record PersonView(long id, String name, String grade, List<GradeView> grades, long version,
            boolean retired, LocalDate retiredFrom, boolean retiredNow, boolean held, List<HoldView> holds, List<Long> patronIds,
            Integer terms, String contact, String tags, List<String> aliases, boolean clashing, String origin,
            List<HoldView> pastRetirements, Integer ownTerms, List<TermsView> termsHistory, String flag, String approver) {
        static PersonView of(Person p, LocalDate today, List<Long> patronIds, boolean clashing) {
            List<GradeView> grades = p.grades().entrySet().stream()
                    .map(e -> new GradeView(e.getKey(), e.getValue())).toList();
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today), grades, p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.retiredOn(today), p.isHeld(),
                    p.getHolds().stream().map(h -> new HoldView(h.getFrom(), h.getTo())).toList(), patronIds,
                    p.termsOn(today), p.getContact(),
                    p.getTags() == null ? "" : p.getTags().replace(",", ", "), p.getAliases(), clashing, p.getOriginSheet(),
                    p.getPastRetirements().stream().map(r -> new HoldView(r.getFrom(), r.getTo())).toList(),
                    p.getTerms(), p.getTermsFrom().stream().map(t -> new TermsView(t.getFrom(), t.getTerms())).toList(),
                    p.flagShownOn(today), p.getApprover() == null ? "" : p.getApprover());
        }
    }

    /** Terms recorded for a person, in force from {@code from} (null terms: none of their own). */
    public record TermsView(LocalDate from, Integer terms) {
    }

    /** A grade recorded for a person, in force from {@code from} (null: the beginning of time). */
    public record GradeView(LocalDate from, String grade) {
    }

    /** The people (by id) to give {@code grade} from {@code from} (missing: the sheet's today), and who asks. */
    public record BulkGradeRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids,
            @NotNull @Pattern(regexp = GradeService.CODE) String grade,
            LocalDate from,
            @NotBlank @Size(max = 200) String user) {
    }

    /** How many people a bulk grade changed and how many it refused. */
    public record BulkGradeView(int changed, int refused) {
    }

    /** The people (by id) to retire from {@code date} (missing: the sheet's today), and who asks. */
    public record BulkRetireRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids,
            LocalDate date,
            @NotBlank @Size(max = 200) String user) {
    }

    /** How many people a bulk retire retired and how many it refused. */
    public record BulkRetireView(int retired, int refused) {
    }

    /** The people (by id) to hold from {@code from} (missing: the sheet's today) to an optional {@code to}, and who asks. */
    public record BulkHoldRequest(@NotNull @Size(max = 10000) List<@NotNull Long> ids,
            LocalDate from, LocalDate to,
            @NotBlank @Size(max = 200) String user) {
    }

    /** How many people a bulk hold held and how many it refused. */
    public record BulkHoldView(int held, int refused) {
    }

    private final PersonService service;
    private final BulkGradeService bulk;
    private final BulkHoldService bulkHold;
    private final BulkRetireService bulkRetire;
    private final AccessService access;
    private final PersonMergeService merges;
    private final PersonTransferService transfers;

    public PersonController(PersonService service, BulkGradeService bulk, BulkRetireService bulkRetire, BulkHoldService bulkHold, AccessService access,
            PersonMergeService merges, PersonTransferService transfers) {
        this.transfers = transfers;
        this.merges = merges;
        this.service = service;
        this.bulk = bulk;
        this.bulkRetire = bulkRetire;
        this.bulkHold = bulkHold;
        this.access = access;
    }

    /** Give each selected person the grade from the date, in list order, as the person form would. */
    @PostMapping("/bulk-grade")
    public BulkGradeView bulkGrade(@PathVariable String sheetId, @Valid @RequestBody BulkGradeRequest request) {
        // Each person a user who may change nothing would grade is refused, as the person form refuses them.
        BulkGradeService.Result r = bulk.grade(sheetId, request.ids(), request.grade(), request.from(), request.user());
        return new BulkGradeView(r.changed(), r.refused());
    }

    /** Retire each selected person from the date, in list order, as the row's retire would. */
    @PostMapping("/bulk-retire")
    public BulkRetireView bulkRetire(@PathVariable String sheetId, @Valid @RequestBody BulkRetireRequest request) {
        BulkRetireService.Result r = bulkRetire.retire(sheetId, request.ids(), request.date(), request.user());
        return new BulkRetireView(r.retired(), r.refused());
    }

    /** Hold each selected person from the from-date to the to-date, in list order, as the row's hold would. */
    @PostMapping("/bulk-hold")
    public BulkHoldView bulkHold(@PathVariable String sheetId, @Valid @RequestBody BulkHoldRequest request) {
        BulkHoldService.Result r = bulkHold.hold(sheetId, request.ids(), request.from(), request.to(), request.user());
        return new BulkHoldView(r.held(), r.refused());
    }

    /** The sheet's people, in list order (by their positions). */
    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId) {
        Map<Long, List<Long>> patrons = service.patrons(sheetId);
        LocalDate today = service.today(sheetId);
        java.util.Set<Long> clashing = service.clashing(sheetId);
        return service.list(sheetId).stream()
                .map(p -> PersonView.of(p, today, patrons.getOrDefault(p.getId(), List.of()),
                        clashing.contains(p.getId())))
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.add(sheetId, request.name(), request.grade(), request.terms(), request.termsFrom(), request.contact(), request.tags(), request.user()));
    }

    @PutMapping("/{id}")
    public PersonView update(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody PersonRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.update(sheetId, id, request.name(), request.grade(), request.gradeFrom(), request.terms(), request.termsFrom(), request.contact(), request.tags(), request.tags() == null,
                request.user(), request.version()));
    }

    /** Record the grade from the sheet's today exactly as saving the person form would (PERSON_EDITED and rollups). */
    @PostMapping("/{id}/grade")
    public PersonView grade(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody GradeRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.regrade(sheetId, id, request.grade(), request.user()));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody RetireRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.retire(sheetId, id, request.date(), request.user()));
    }

    /** Unretire a retired person on the sheet's today; anyone not retired is refused. */
    @PostMapping("/{id}/unretire")
    public PersonView unretire(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody UserRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.unretire(sheetId, id, request.user()));
    }

    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody HoldRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.hold(sheetId, id, request.from(), request.to(), request.user()));
    }

    /** A steward flags the person: while the sheet's today is on or before the until date, only a steward opens their claims. */
    @PostMapping("/{id}/flag")
    public PersonView flag(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody FlagRequest request) {
        access.requireEditor(sheetId, request.user());
        if (!access.isSteward(sheetId, request.user())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a steward can flag a person");
        }
        return view(sheetId, service.flag(sheetId, id, request.reason(), request.until(), request.user()));
    }

    /** Name the person's approver: that user may approve or reject their PENDING claims as a steward may. */
    @PostMapping("/{id}/approver")
    public PersonView approver(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody ApproverRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.setApprover(sheetId, id, request.approver(), request.user()));
    }

    /** Swap the person with the one above or below; the top cannot move up nor the bottom down. */
    @PostMapping("/{id}/move")
    public PersonView move(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody MoveRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.move(sheetId, id, "up".equals(request.direction()), request.user()));
    }

    @PostMapping("/{id}/patrons")
    public PersonView addPatron(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody PatronRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.addPatron(sheetId, id, request.patronId(), request.user()));
    }

    @PostMapping("/{id}/aliases")
    public PersonView addAlias(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody AliasRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.addAlias(sheetId, id, request.alias(), request.user()));
    }

    /** A steward merges the person into another; the merged person leaves the sheet. Returns the other. */
    @PostMapping("/{id}/merge")
    public PersonView merge(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody MergeRequest request) {
        access.requireEditor(sheetId, request.user());
        access.requireSteward(sheetId, request.user(), "Only a steward can merge people");
        return view(sheetId, merges.merge(sheetId, id, request.intoId(), request.user()));
    }

    /**
     * The steward who made the last merge into the person undoes it, on the same sheet-today: the merged
     * person is back at the end of the list. Returns the person restored.
     */
    @PostMapping("/{id}/merge-undo")
    public PersonView undoMerge(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody UserRequest request) {
        access.requireEditor(sheetId, request.user());
        access.requireSteward(sheetId, request.user(), "Only a steward can undo a merge");
        return view(sheetId, merges.undoMerge(sheetId, id, request.user()));
    }

    /** A steward transfers the person to another sheet; they leave this one entirely. */
    @PostMapping("/{id}/transfer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transfer(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody TransferRequest request) {
        access.requireEditor(sheetId, request.user());
        access.requireSteward(sheetId, request.user(), "Only a steward can transfer people");
        transfers.transfer(sheetId, id, request.toSheet(), request.user());
    }

    /** A steward undoes, on the day the person arrived, the transfer that brought them to this sheet. */
    @PostMapping("/{id}/transfer-undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transferUndo(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody UserRequest request) {
        access.requireEditor(sheetId, request.user());
        access.requireSteward(sheetId, request.user(), "Only a steward can undo a transfer");
        transfers.undo(sheetId, id, request.user());
    }

    @PostMapping("/{id}/watch")
    public PersonView watch(@PathVariable String sheetId, @PathVariable long id,
            @Valid @RequestBody WatchRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.watch(sheetId, id, request.on(), request.user()));
    }

    /** The ids of the people the user watches on the sheet. */
    @GetMapping("/watched")
    public List<Long> watched(@PathVariable String sheetId, @RequestParam String user) {
        return service.watched(sheetId, user);
    }

    private PersonView view(String sheetId, Person p) {
        return PersonView.of(p, service.today(sheetId), service.patrons(sheetId).getOrDefault(p.getId(), List.of()),
                service.clashing(sheetId).contains(p.getId()));
    }

    /** Someone else saved the person after the editor loaded it (also raised by a race at commit). */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
    public void stale() {
    }
}
