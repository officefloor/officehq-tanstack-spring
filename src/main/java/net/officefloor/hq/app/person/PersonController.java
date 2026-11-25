package net.officefloor.hq.app.person;

import net.officefloor.hq.app.role.RoleService;
import jakarta.persistence.OptimisticLockException;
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

/** The people on a sheet: list them (in list order), add one, edit one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /**
     * A person's fields as the form submits them. A blank name is refused (400); a name already in
     * use on the sheet, ignoring case and surrounding spaces, is refused (409). An edit carries the
     * version the editor loaded; when someone else has saved the person since, it is refused (412).
     * An edit records the grade from {@code gradeFrom} (none: the sheet's today); an add gives the
     * person their first grade, in force from the beginning of time.
     */
    public record PersonForm(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Pattern(regexp = "[ABC]") String grade,
            LocalDate gradeFrom,
            @Min(0) @Max(36500) Integer terms,
            @Size(max = 200) String contact,
            @NotBlank @Size(max = 100) String user,
            Long version) {}

    /** Retire a person from a date; a missing date takes the sheet's today. */
    public record RetireForm(LocalDate date, @NotBlank @Size(max = 100) String user) {}

    /** One of a person's grades, in force from {@code from} (none: the beginning of time). */
    public record GradeView(LocalDate from, String grade) {}

    /**
     * A person as shown; {@code grade} is the one in force on the sheet's today, {@code grades} all of
     * them, earliest first. {@code version} is what an editor sends back when it saves.
     */
    public record PersonView(Long id, String name, String grade, List<GradeView> grades, long version,
                             boolean retired, LocalDate retiredFrom, boolean held,
                             List<HoldView> holds, Integer terms, String contact, List<String> aliases,
                             boolean clashing, String originSheetId) {
        static PersonView of(Person p, LocalDate today) {
            return of(p, today, false);
        }

        /** {@code clashing}: the person's name or an alias is in use on another sheet of the tree. */
        static PersonView of(Person p, LocalDate today, boolean clashing) {
            List<GradeView> grades = new ArrayList<>();
            grades.add(new GradeView(null, p.getFirstGrade()));
            p.getGradesFrom().forEach((from, grade) -> grades.add(new GradeView(from, grade)));
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today), grades, p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.isHeld(),
                    p.getHolds().stream().map(h -> new HoldView(h.getFrom(), h.getTo())).toList(), p.getTerms(),
                    p.getContact(), p.getAliases(), clashing, p.getOriginSheetId());
        }
    }

    private final PersonService service;
    private final SheetService sheets;

    private final RoleService roles;
    private final BulkGradeService bulkGrade;
    private final MergeService merges;
    private final TransferService transfers;

    public PersonController(PersonService service, SheetService sheets, RoleService roles,
                            BulkGradeService bulkGrade, MergeService merges, TransferService transfers) {
        this.merges = merges;
        this.transfers = transfers;
        this.roles = roles;
        this.bulkGrade = bulkGrade;
        this.service = service;
        this.sheets = sheets;
    }

    private PersonView view(String sheetId, Person p) {
        return PersonView.of(p, sheets.today(sheetId), PersonService.clashes(p, service.treeNames(sheetId)));
    }

    @GetMapping
    public List<PersonView> list(@PathVariable String sheetId) {
        List<Person> people = service.list(sheetId);
        LocalDate today = sheets.today(sheetId);
        java.util.Set<String> treeNames = service.treeNames(sheetId);
        return people.stream().map(p -> PersonView.of(p, today, PersonService.clashes(p, treeNames))).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable String sheetId, @Valid @RequestBody PersonForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.add(sheetId, form.user(), form.name(), form.grade(), form.terms(),
                form.contact()));
    }

    @PutMapping("/{id}")
    public PersonView edit(@PathVariable String sheetId, @PathVariable Long id,
                           @Valid @RequestBody PersonForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.edit(sheetId, form.user(), id, form.version(), form.name(), form.grade(),
                form.gradeFrom(), form.terms(), form.contact()));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable String sheetId, @PathVariable Long id,
                             @Valid @RequestBody RetireForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.retire(sheetId, form.user(), id, form.date()));
    }

    /** A grade to give the selected people together, from {@code from} (none: the sheet's today). */
    public record BulkGradeForm(@NotNull List<Long> ids, @NotNull @Pattern(regexp = "[ABC]") String grade,
                                LocalDate from, @NotBlank @Size(max = 100) String user) {}

    /** Gives the selected people, in list order, the grade as the person form would: how many changed. */
    @PostMapping("/grade")
    public BulkGradeService.Result grade(@PathVariable String sheetId, @Valid @RequestBody BulkGradeForm form) {
        // A viewer (or anyone on an archived sheet) changes nothing: none changed, as the other bulk actions.
        return bulkGrade.grade(sheetId, form.user(), form.ids(), form.grade(), form.from());
    }

    /** One of a person's holds: from {@code from} to {@code to} (none: open-ended). */
    public record HoldView(LocalDate from, LocalDate to) {}

    /** A hold to add: from {@code from} (none: the sheet's today) to {@code to} (none: open-ended). */
    public record HoldForm(LocalDate from, LocalDate to, @NotBlank @Size(max = 100) String user) {}

    /** Adds a hold to the person; one ending before it starts is refused (400). */
    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody HoldForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.hold(sheetId, form.user(), id, form.from(), form.to()));
    }

    /** Which way to move a person in the list: {@code up} or {@code down}. */
    public record MoveForm(@NotNull @Pattern(regexp = "up|down") String direction,
                           @NotBlank @Size(max = 100) String user) {}

    /** Moves the person one place up or down the list; past the top or bottom is refused (409). */
    @PostMapping("/{id}/move")
    public PersonView move(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody MoveForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.move(sheetId, form.user(), id, "up".equals(form.direction())));
    }

    /** An alias to add to a person. */
    public record AliasForm(@Size(max = 100) String alias, @NotBlank @Size(max = 100) String user) {}

    /** Adds an alias; a blank one is refused (400), one in use as a name or alias on the sheet (409). */
    @PostMapping("/{id}/aliases")
    public PersonView addAlias(@PathVariable String sheetId, @PathVariable Long id,
                               @Valid @RequestBody AliasForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, service.addAlias(sheetId, form.user(), id, form.alias()));
    }

    /** The person to merge this one into. */
    public record MergeForm(@NotNull Long intoId, @NotBlank @Size(max = 100) String user) {}

    /**
     * A steward merges the person into another: the other, as it stands after the merge. Refused (403)
     * to anyone else, and (409) into the same person or when either is retired.
     */
    @PostMapping("/{id}/merge")
    public PersonView merge(@PathVariable String sheetId, @PathVariable Long id, @Valid @RequestBody MergeForm form) {
        roles.requireEditor(sheetId, form.user());
        return view(sheetId, merges.merge(sheetId, form.user(), id, form.intoId()));
    }

    /** The id of the sheet to transfer the person to. */
    public record TransferForm(@NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String toSheetId, @NotBlank @Size(max = 100) String user) {}

    /**
     * A steward transfers the person to another sheet: the person as they arrived there. Refused (403)
     * to anyone else, and (409) for a retired person, this sheet's own id, or a name, alias or contact
     * already on the other sheet.
     */
    @PostMapping("/{id}/transfer")
    public PersonView transfer(@PathVariable String sheetId, @PathVariable Long id,
                               @Valid @RequestBody TransferForm form) {
        roles.requireEditor(sheetId, form.user());
        Person arrived = transfers.transfer(sheetId, form.user(), id, form.toSheetId());
        return PersonView.of(arrived, sheets.today(arrived.getSheetId()));
    }

    /** A save that lost a race for a name to another user is refused like any duplicate name. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void nameTaken() {}

    /** A save that lost a race with another user's save of the same person (see {@link Person#getVersion()}). */
    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
    public void stale() {}
}
