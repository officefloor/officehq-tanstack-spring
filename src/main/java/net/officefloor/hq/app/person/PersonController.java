package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.role.RoleService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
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

/** The people on a sheet: list, add, edit, retire, hold, move, alias, merge and transfer them. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /**
     * The person form. {@code version} is the version of the person the editor loaded (none on an add).
     * An edit records the grade from {@code gradeFrom} (none: the sheet's today); an add gives the
     * person their first grade, in force from the beginning of time.
     */
    public record PersonForm(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            LocalDate gradeFrom,
            @Min(0) @Max(36500) Integer terms,
            LocalDate termsFrom,
            @Size(max = 200) String contact,
            @Size(max = 1000) String tags,
            Long version,
            @NotBlank @Size(max = 100) String user) {}

    /** Retire a person from a date; a missing date takes the sheet's today. */
    public record RetireForm(LocalDate date, @NotBlank @Size(max = 100) String user) {}

    /** Unretire a person, on the sheet's today. */
    public record UnretireForm(@NotBlank @Size(max = 100) String user) {}

    /** One of a person's past retirements: from its from-date to the day they were unretired. */
    public record RetirementView(LocalDate from, LocalDate to) {}

    /** One SNAPSHOT written for a person: the day being left and their due-total on it. */
    public record SnapshotView(LocalDate day, String dueTotal) {}

    /** One of a person's grades, in force from {@code from} (none: the beginning of time). */
    public record GradeView(LocalDate from, String grade) {}

    /** One of a person's own terms (none: they have none), in force from {@code from} (none: the beginning of time). */
    public record TermsView(LocalDate from, Integer terms) {}

    /**
     * A person as shown; {@code grade} is the one in force on the sheet's today, {@code grades} all of
     * them, earliest first; {@code terms} the person's own terms in force on the sheet's today,
     * {@code firstTerms} those from the beginning of time and {@code termsHistory} all of them, earliest
     * first. {@code clashing}: their name or an alias is in use elsewhere in the tree.
     */
    public record PersonView(Long id, String name, String grade, List<GradeView> grades, long version,
                             boolean retired, LocalDate retiredFrom, boolean held, List<HoldView> holds,
                             Integer terms, Integer firstTerms, List<TermsView> termsHistory, String contact, List<String> tags, List<String> aliases, boolean clashing,
                             String originSheetId, List<RetirementView> retirements, List<SnapshotView> snapshots,
                             String flagReason, LocalDate flagUntil, String flagShown, String approver) {
        static PersonView of(Person p, LocalDate today, Set<String> treeNames, List<PersonSnapshot> snapshots) {
            List<GradeView> grades = new ArrayList<>();
            grades.add(new GradeView(null, p.getFirstGrade()));
            p.getGradesFrom().forEach((from, grade) -> grades.add(new GradeView(from, grade)));
            List<TermsView> terms = new ArrayList<>();
            terms.add(new TermsView(null, p.getTerms()));
            p.getTermsFrom().forEach((from, t) -> terms.add(new TermsView(from, t)));
            return new PersonView(p.getId(), p.getName(), today != null ? p.gradeOn(today) : p.getFirstGrade(),
                    grades, p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.isHeld(),
                    p.getHolds().stream().map(h -> new HoldView(h.getFrom(), h.getTo())).toList(),
                    p.termsOn(today), p.getTerms(), terms, p.getContact(), p.getTags(), p.getAliases(), PersonService.clashes(p, treeNames),
                    p.getOriginSheetId(),
                    p.getRetirements().stream().map(r -> new RetirementView(r.getFrom(), r.getTo())).toList(),
                    snapshots.stream().map(s -> new SnapshotView(s.getDay(), s.getDueTotal())).toList(),
                    p.getFlagReason(), p.getFlagUntil(), p.isFlaggedOn(today) ? p.getFlagReason() : "",
                    p.getApprover() == null ? "" : p.getApprover());
        }
    }

    private final PersonService service;
    private final SheetService sheets;
    private final RoleService roles;
    private final BulkGradeService bulkGrade;
    private final BulkRetireService bulkRetire;
    private final BulkHoldService bulkHold;
    private final MergeService merges;
    private final TransferService transfers;

    public PersonController(PersonService service, SheetService sheets, RoleService roles,
                            BulkGradeService bulkGrade, BulkRetireService bulkRetire, MergeService merges,
                            TransferService transfers, BulkHoldService bulkHold) {
        this.service = service;
        this.sheets = sheets;
        this.roles = roles;
        this.bulkGrade = bulkGrade;
        this.bulkRetire = bulkRetire;
        this.bulkHold = bulkHold;
        this.merges = merges;
        this.transfers = transfers;
    }

    private PersonView view(String sheetId, Person person) {
        return PersonView.of(person, sheets.today(sheetId), service.treeNames(sheetId),
                service.snapshots(sheetId).getOrDefault(person.getId(), List.of()));
    }

    /** The people on the sheet, in list order. */
    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId) {
        List<Person> people = service.list(sheetId);
        LocalDate today = sheets.today(sheetId);
        Set<String> treeNames = service.treeNames(sheetId);
        Map<Long, List<PersonSnapshot>> snapshots = service.snapshots(sheetId);
        return people.stream().map(p -> PersonView.of(p, today, treeNames,
                snapshots.getOrDefault(p.getId(), List.of()))).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.add(sheetId, form.user(), form.name(), form.grade(), form.terms(),
                form.termsFrom(), form.contact(), ClaimService.cleanTags(form.tags())));
    }

    @PutMapping("/{id}")
    public PersonView edit(@PathVariable String sheetId, @PathVariable Long id,
                           @Valid @RequestBody PersonForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.edit(sheetId, form.user(), id, form.version(), form.name(), form.grade(),
                form.gradeFrom(), form.terms(), form.termsFrom(), form.contact(),
                ClaimService.cleanTags(form.tags())));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable String sheetId, @PathVariable Long id,
                             @Valid @RequestBody RetireForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.retire(sheetId, form.user(), id, form.date()));
    }

    /** Unretires a retired person on the sheet's today; (409) for anyone not retired. */
    @PostMapping("/{id}/unretire")
    public PersonView unretire(@PathVariable String sheetId, @PathVariable Long id,
                               @Valid @RequestBody UnretireForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.unretire(sheetId, form.user(), id));
    }

    /** A grade to give the selected people together, from {@code from} (none: the sheet's today). */
    public record BulkGradeForm(@NotNull List<Long> ids, @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
                                LocalDate from, @NotBlank @Size(max = 100) String user) {}

    /** Gives the selected people, in list order, the grade as the person form would: how many changed. */
    @PostMapping("/grade")
    public BulkGradeService.Result grade(@PathVariable String sheetId, @Valid @RequestBody BulkGradeForm form) {
        // A viewer (or anyone on an archived sheet) changes nothing: none changed, as the other bulk actions.
        return bulkGrade.grade(sheetId, form.user(), form.ids(), form.grade(), form.from());
    }

    /** A grade to give one person from the sheet's today; {@code version} is the version the row shows. */
    public record GradeForm(@NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade, Long version,
                            @NotBlank @Size(max = 100) String user) {}

    /**
     * Gives one person a grade from the sheet's today, saved exactly as the person form would save it
     * (name, terms, contact and tags kept), so it writes its PERSON_EDITED and rollup lines.
     */
    @PostMapping("/{id}/grade")
    public PersonView gradeOne(@PathVariable String sheetId, @PathVariable Long id,
                               @Valid @RequestBody GradeForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.grade(sheetId, form.user(), id, form.version(), form.grade()));
    }

    /** The selected people to retire together, from {@code date} (none: the sheet's today). */
    public record BulkRetireForm(@NotNull List<Long> ids, LocalDate date, @NotBlank @Size(max = 100) String user) {}

    /** Retires the selected people, in list order, as the row's retire would: how many were retired. */
    @PostMapping("/retire")
    public BulkRetireService.Result retire(@PathVariable String sheetId, @Valid @RequestBody BulkRetireForm form) {
        // A viewer (or anyone on an archived sheet) changes nothing: none retired, as the other bulk actions.
        return bulkRetire.retire(sheetId, form.user(), form.ids(), form.date());
    }

    /** The selected people to hold together: from {@code from} (none: the sheet's today) to {@code to} (none: open-ended). */
    public record BulkHoldForm(@NotNull List<Long> ids, LocalDate from, LocalDate to,
                               @NotBlank @Size(max = 100) String user) {}

    /** Holds the selected people, in list order, as the row's hold would: how many were held. */
    @PostMapping("/hold")
    public BulkHoldService.Result hold(@PathVariable String sheetId, @Valid @RequestBody BulkHoldForm form) {
        // A viewer (or anyone on an archived sheet) changes nothing: none held, as the other bulk actions.
        return bulkHold.hold(sheetId, form.user(), form.ids(), form.from(), form.to());
    }

    /** One of a person's holds: from {@code from} to {@code to} (none: open-ended). */
    public record HoldView(LocalDate from, LocalDate to) {}

    /** A hold to add: from {@code from} (none: the sheet's today) to {@code to} (none: open-ended). */
    public record HoldForm(LocalDate from, LocalDate to, @NotBlank @Size(max = 100) String user) {}

    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable String sheetId, @PathVariable Long id,
                           @Valid @RequestBody HoldForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.hold(sheetId, form.user(), id, form.from(), form.to()));
    }

    /** A flag to give a person: its reason and the last day it is in force (none: the sheet's today). */
    public record FlagForm(@Size(max = 200) String reason, LocalDate until, @NotBlank @Size(max = 100) String user) {}

    /** A steward flags the person (see {@link PersonService#flag}). */
    @PostMapping("/{id}/flag")
    public PersonView flag(@PathVariable String sheetId, @PathVariable Long id,
                           @Valid @RequestBody FlagForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.flag(sheetId, form.user(), id, form.reason(), form.until()));
    }

    /** An approver to give a person: a user name (blank: none). */
    public record ApproverForm(@Size(max = 100) String approver, @NotBlank @Size(max = 100) String user) {}

    /** An editor sets the person's approver (see {@link PersonService#setApprover}). */
    @PostMapping("/{id}/approver")
    public PersonView approver(@PathVariable String sheetId, @PathVariable Long id,
                               @Valid @RequestBody ApproverForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.setApprover(sheetId, form.user(), id, form.approver()));
    }

    /** Move a person one place up or down the list. */
    public record MoveForm(@NotNull @Pattern(regexp = "up|down") String direction,
                           @NotBlank @Size(max = 100) String user) {}

    @PostMapping("/{id}/move")
    public PersonView move(@PathVariable String sheetId, @PathVariable Long id,
                           @Valid @RequestBody MoveForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.move(sheetId, form.user(), id, "up".equals(form.direction())));
    }

    /** An alias to add to a person (a blank one is refused). */
    public record AliasForm(@Size(max = 100) String alias, @NotBlank @Size(max = 100) String user) {}

    @PostMapping("/{id}/aliases")
    public PersonView addAlias(@PathVariable String sheetId, @PathVariable Long id,
                               @Valid @RequestBody AliasForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.addAlias(sheetId, form.user(), id, form.alias()));
    }

    /** The person to merge this one into. */
    public record MergeForm(@NotNull Long intoId, @NotBlank @Size(max = 100) String user) {}

    /**
     * Merges the person into another (see {@link MergeService}). Refused (403) to anyone but a steward
     * to anyone else, and (409) into the same person or when either is retired.
     */
    @PostMapping("/{id}/merge")
    public PersonView merge(@PathVariable String sheetId, @PathVariable Long id,
                            @Valid @RequestBody MergeForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, merges.merge(sheetId, form.user(), id, form.intoId()));
    }

    /** Who undoes the merge. */
    public record MergeUndoForm(@NotBlank @Size(max = 100) String user) {}

    /**
     * Undoes the last merge into the person (see {@link MergeService#undo}): returns the person merged
     * into them, back on the sheet. Refused (403) to anyone but the steward who made it, and (409) for
     * a person with no merge to undo or on any later day.
     */
    @PostMapping("/{id}/merge-undo")
    public PersonView mergeUndo(@PathVariable String sheetId, @PathVariable Long id,
                                @Valid @RequestBody MergeUndoForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, merges.undo(sheetId, form.user(), id));
    }

    /** The sheet to transfer the person to. */
    public record TransferForm(@Size(max = 100) String toSheetId, @NotBlank @Size(max = 100) String user) {}

    /**
     * Transfers the person to another sheet (see {@link TransferService}). Refused (403) to anyone but
     * a steward, and (409) for a retired person, this sheet's own id, or a name, alias or contact
     * already in use there.
     */
    @PostMapping("/{id}/transfer")
    public PersonView transfer(@PathVariable String sheetId, @PathVariable Long id,
                               @Valid @RequestBody TransferForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, transfers.transfer(sheetId, form.user(), id, form.toSheetId()));
    }

    /** Who undoes the transfer. */
    public record TransferUndoForm(@NotBlank @Size(max = 100) String user) {}

    /**
     * Undoes the transfer that brought the person here (see {@link TransferService#undo}). Refused
     * (403) to anyone but a steward, and (409) for a person not transferred in on the sheet's today.
     */
    @PostMapping("/{id}/transfer-undo")
    public PersonView transferUndo(@PathVariable String sheetId, @PathVariable Long id,
                                   @Valid @RequestBody TransferUndoForm form) {
        roles.requireEditor(sheetId, form.user());
        Person back = transfers.undo(sheetId, form.user(), id);
        return view(back.getSheetId(), back);
    }

    /** Two users adding the same name (or contact) at once: the second is refused like any repeat. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadyTaken() {}

    /** Two users saving the same person at once: the second is refused as stale. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
    public void savedMeanwhile() {}
}
