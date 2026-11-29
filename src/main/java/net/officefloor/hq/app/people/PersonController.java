package net.officefloor.hq.app.people;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.session.CurrentUser;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The people on a sheet: listed by their positions (a new person at the end), added and edited through one form. */
@RestController
@RequestMapping("/api/sheets/{sheet}/people")
public class PersonController {

    /** {@code patronIds}: the people this person has named as patrons, in the order named. */
    /** {@code clashing}: whether their name or an alias is used, as a name or alias, on another sheet of the
     *  sheet's tree (its ancestors and descendants). */
    /** {@code grade}: the grade in force on the sheet's today; {@code grades}: every grade recorded, each from its
     *  date (null: from the beginning of time). */
    public record PersonView(long id, String name, Grade grade, long version, String retiredFrom, boolean held,
                             List<Long> patronIds, List<GradeView> grades, List<HoldView> holds,
                             boolean watched, Integer terms, boolean retiredReached, String contact,
                             List<String> aliases, boolean clashing, String origin,
                             List<RetirementView> retirements, List<String> tags,
                             List<SnapshotView> snapshots, String flag, String approver) {
        /** {@code today}: the sheet's today, on which the grade shown is in force; {@code watched}: whether the
         *  signed-in user watches the person; {@code retiredReached}: whether the retirement date is reached on today
         *  (their OPEN and PENDING claims then count in no live total). */
        static PersonView of(Person p, LocalDate today, List<Long> patronIds, boolean watched, List<String> aliases,
                              boolean clashing, List<net.officefloor.hq.app.rollup.PersonSnapshot> snapshots) {
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today), p.getVersion(),
                    p.getRetiredFrom() == null ? null : p.getRetiredFrom().toString(), p.isHeld(), patronIds,
                    p.getGrades().stream().map(g -> new GradeView(
                            g.getFromDate() == null ? null : g.getFromDate().toString(), g.getGrade())).toList(),
                    p.getHolds().stream().map(h -> new HoldView(
                            h.getFromDate() == null ? null : h.getFromDate().toString(),
                            h.getToDate() == null ? null : h.getToDate().toString())).toList(), watched, p.termsOn(today),
                    p.retiredOn(today), p.getContact(), aliases, clashing, p.getOriginSheet(),
                    p.getRetirements().stream().map(r -> new RetirementView(
                            r.getFromDate().toString(), r.getToDate().toString())).toList(), p.getTags(),
                    snapshots.stream().map(s -> new SnapshotView(s.getDay().toString(), s.getDueTotal())).toList(),
                    p.flagShownOn(today), p.getApprover());
        }
    }

    /** A grade recorded for a person, in force from {@code from} (null: from the beginning of time). */
    public record GradeView(String from, Grade grade) {}

    /** A SNAPSHOT written for a person: the day the sheet's today was leaving and their due-total on it. */
    public record SnapshotView(String day, String dueTotal) {}

    /** A past retirement of a person, from {@code from} to {@code to}, the day they were unretired. */
    public record RetirementView(String from, String to) {}

    /** A hold on a person, from {@code from} (null: from the beginning of time) to {@code to} (null: open-ended). */
    public record HoldView(String from, String to) {}

    /** A hold to add: from this date (blank: the sheet's today) to this one (blank: open-ended). */
    public record HoldForm(@Size(max = 20) String from, @Size(max = 20) String to) {}

    /** A patron to name: another person on the sheet, by id. */
    public record PatronForm(@NotNull Long patronId) {}

    /** A retirement: from this date, blank for the sheet's today. */
    public record RetireForm(@Size(max = 20) String from) {}

    /** An add or a save; a save carries the version of the person its editor loaded, and records the grade from
     *  {@code gradeFrom} (blank: the sheet's today). An add's grade applies from the beginning of time.
     *  {@code terms}: the person's own terms in days, blank for none, recorded from {@code termsFrom} (blank: from the
     *  beginning of time). */
    public record PersonForm(@NotBlank @Size(max = 200) String name, @NotNull Grade grade, Long version,
                             @Size(max = 20) String gradeFrom, @Size(max = 20) String terms,
                             @Size(max = 20) String termsFrom, @Size(max = 200) String contact, @Size(max = 1000) String tags) {}

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final PersonService service;
    private final SheetService sheets;
    private final net.officefloor.hq.app.settings.SettingService settings;
    private final PersonTransferService transfers;
    private final ImportPeopleService imports;
    private final net.officefloor.hq.app.rollup.Rollup rollup;

    public PersonController(PersonService service, SheetService sheets,
                            net.officefloor.hq.app.settings.SettingService settings,
                            PersonTransferService transfers, ImportPeopleService imports,
                            net.officefloor.hq.app.rollup.Rollup rollup) {
        this.rollup = rollup;
        this.imports = imports;
        this.transfers = transfers;
        this.service = service;
        this.sheets = sheets;
        this.settings = settings;
    }

    @GetMapping
    public List<PersonView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        String user = CurrentUser.require(session);
        java.util.Set<Long> watched = service.watchedIds(sheet, user);
        Map<Long, List<Long>> patrons = service.patrons(sheet).stream().collect(Collectors.groupingBy(
                PersonPatron::getPersonId, Collectors.mapping(PersonPatron::getPatronId, Collectors.toList())));
        Map<Long, List<String>> aliases = service.aliases(sheet).stream().collect(Collectors.groupingBy(
                PersonAlias::getPersonId, Collectors.mapping(PersonAlias::getAlias, Collectors.toList())));
        LocalDate today = sheets.today(sheet);
        java.util.Set<Long> clashing = service.clashingIds(sheet);
        List<Person> listed = service.list(sheet);
        var snapshots = rollup.snapshotsOf(listed.stream().map(Person::getId).toList());
        return listed.stream()
                .map(p -> PersonView.of(p, today, patrons.getOrDefault(p.getId(), List.of()),
                        watched.contains(p.getId()), aliases.getOrDefault(p.getId(), List.of()),
                        clashing.contains(p.getId()), snapshots.getOrDefault(p.getId(), List.of()))).toList();
    }

    /** Name another person on the sheet as this person's patron. */
    @PostMapping("/{id}/patrons")
    public PersonView addPatron(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                                @Valid @RequestBody PatronForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.addPatron(sheet, user, id, body.patronId()));
    }

    /** Start or stop the signed-in user watching the person. */
    public record WatchForm(@NotNull Boolean on) {}

    @PostMapping("/{id}/watch")
    public PersonView watch(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                            @Valid @RequestBody WatchForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.watch(sheet, user, id, body.on()));
    }

    /** The person as listed, with their patrons. */
    private PersonView view(String sheet, String user, Person p) {
        return PersonView.of(p, sheets.today(sheet), service.patrons(sheet).stream()
                .filter(pp -> pp.getPersonId().equals(p.getId())).map(PersonPatron::getPatronId).toList(),
                service.watchedIds(sheet, user).contains(p.getId()),
                service.aliases(sheet).stream().filter(a -> a.getPersonId().equals(p.getId()))
                        .map(PersonAlias::getAlias).toList(),
                service.clashingIds(sheet).contains(p.getId()),
                rollup.snapshotsOf(List.of(p.getId())).getOrDefault(p.getId(), List.of()));
    }

    /** An alias to give the person. */
    public record AliasForm(@NotBlank @Size(max = 200) String alias) {}

    /** Give the person an alias: another name they are found by. */
    @PostMapping("/{id}/aliases")
    public PersonView addAlias(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                               @Valid @RequestBody AliasForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.addAlias(sheet, user, id, body.alias()));
    }

    @PostMapping
    public PersonView add(@PathVariable @Pattern(regexp = ID) String sheet,
                          @Valid @RequestBody PersonForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.add(sheet, user, body.name(), body.grade(), body.terms(), body.contact(), body.tags()));
    }

    /** The import box: lines of name,grade,terms,contact. */
    public record ImportForm(@NotNull @Size(max = 100_000) String text) {}

    /** How many people an import added and how many it updated. */
    public record ImportResult(int added, int updated) {}

    @PostMapping("/import")
    public ImportResult importPeople(@PathVariable @Pattern(regexp = ID) String sheet,
                                     @Valid @RequestBody ImportForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        ImportPeopleService.Result r = imports.importPeople(sheet, user, body.text());
        return new ImportResult(r.added(), r.updated());
    }

    @PutMapping("/{id}")
    public PersonView update(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                             @Valid @RequestBody PersonForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        if (body.version() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "version required");
        }
        return view(sheet, user, service.update(sheet, user, id, body.version(), body.name(), body.grade(),
                body.gradeFrom(), body.terms(), body.termsFrom(), body.contact(), body.tags()));
    }

    /** The grade chosen on a person's row. */
    public record InlineGradeForm(@NotNull Grade grade) {}

    /** Save the grade chosen on the person's row, from the sheet's today, as the person form would. */
    @PostMapping("/{id}/grade")
    public PersonView inlineGrade(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                                  @Valid @RequestBody InlineGradeForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.inlineGrade(sheet, user, id, body.grade()));
    }

    /** A bulk grade: the selected people, the grade, and the date it applies from (blank: the sheet's today). */
    public record BulkGradeForm(@NotNull List<Long> ids, @NotNull Grade grade, @Size(max = 20) String from) {}

    /** How many people were given the grade. */
    public record BulkGradeResult(int changed) {}

    @PostMapping("/bulk-grade")
    public BulkGradeResult bulkGrade(@PathVariable @Pattern(regexp = ID) String sheet,
                                     @Valid @RequestBody BulkGradeForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        // a viewer's bulk action goes through with nothing done
        if (!settings.roleOf(sheet, user).mayChange()) return new BulkGradeResult(0);
        return new BulkGradeResult(service.bulkGrade(sheet, user, body.ids(), body.grade(), body.from()));
    }

    /** A bulk retirement: the selected people and the date they retire from (blank: the sheet's today). */
    public record BulkRetireForm(@NotNull List<Long> ids, @Size(max = 20) String from) {}

    /** How many people were retired. */
    public record BulkRetireResult(int retired) {}

    @PostMapping("/bulk-retire")
    public BulkRetireResult bulkRetire(@PathVariable @Pattern(regexp = ID) String sheet,
                                       @Valid @RequestBody BulkRetireForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        // a viewer's bulk action goes through with nothing done
        if (!settings.roleOf(sheet, user).mayChange()) return new BulkRetireResult(0);
        return new BulkRetireResult(service.bulkRetire(sheet, user, body.ids(), body.from()));
    }

    /** A bulk hold: the selected people, from this date (blank: the sheet's today) to this one (blank: open-ended). */
    public record BulkHoldForm(@NotNull List<Long> ids, @Size(max = 20) String from, @Size(max = 20) String to) {}

    /** How many people were held. */
    public record BulkHoldResult(int held) {}

    @PostMapping("/bulk-hold")
    public BulkHoldResult bulkHold(@PathVariable @Pattern(regexp = ID) String sheet,
                                   @Valid @RequestBody BulkHoldForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        // a viewer's bulk action goes through with nothing done
        if (!settings.roleOf(sheet, user).mayChange()) return new BulkHoldResult(0);
        return new BulkHoldResult(service.bulkHold(sheet, user, body.ids(), body.from(), body.to()));
    }

    /** A move: the person swaps places with the one above ({@code up}) or below them. */
    public record MoveForm(@NotNull @Pattern(regexp = "up|down") String direction) {}

    @PostMapping("/{id}/move")
    public PersonView move(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                           @Valid @RequestBody MoveForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.move(sheet, user, id, "up".equals(body.direction())));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                             @Valid @RequestBody RetireForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.retire(sheet, user, id, body.from()));
    }

    /** Unretire a retired person on the sheet's today. */
    @PostMapping("/{id}/unretire")
    public PersonView unretire(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                               HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.unretire(sheet, user, id));
    }

    /** Add a hold on the person, from a date to an optional date. */
    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                           @Valid @RequestBody HoldForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.hold(sheet, user, id, body.from(), body.to()));
    }

    /** A flag: its reason and the date it is in force until. */
    public record FlagForm(@Size(max = 200) String reason, @Size(max = 20) String until) {}

    /** Flag the person (steward only) with a reason until a date. */
    @PostMapping("/{id}/flag")
    public PersonView flag(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                           @Valid @RequestBody FlagForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.flag(sheet, user, id, body.reason(), body.until()));
    }

    /** An approver: a user name (blank: none). */
    public record ApproverForm(@Size(max = 200) String user) {}

    /** Name the person's approver, who may approve or reject their PENDING claims as a steward may. */
    @PostMapping("/{id}/approver")
    public PersonView approver(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                               @Valid @RequestBody ApproverForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.setApprover(sheet, user, id, body.user()));
    }

    /** A merge: the person on the sheet the row's person is merged into, by id. */
    public record MergeForm(@NotNull Long intoId) {}

    /** Merge the person into another (steward only): the person leaves the sheet; the other, as listed, is returned. */
    @PostMapping("/{id}/merge")
    public PersonView merge(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                            @Valid @RequestBody MergeForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        return view(sheet, user, service.merge(sheet, user, id, body.intoId()));
    }

    /** Undo the last merge into the person (only the steward who made it, on the same sheet-today): the merged person
     *  is back at the end of the list with the claims that came from them and their own aliases. */
    @PostMapping("/{id}/merge-undo")
    public ResponseEntity<Void> mergeUndo(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                                          HttpSession session) {
        String user = CurrentUser.require(session);
        service.undoMerge(sheet, user, id);
        return ResponseEntity.noContent().build();
    }

    /** A transfer: the id of the sheet the row's person is transferred to. */
    public record TransferForm(@NotBlank @Pattern(regexp = ID) String toSheet) {}

    /** Transfer the person to another sheet (steward only): the person leaves this sheet. */
    @PostMapping("/{id}/transfer")
    public ResponseEntity<Void> transfer(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                                         @Valid @RequestBody TransferForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        transfers.transfer(sheet, user, id, body.toSheet());
        return ResponseEntity.noContent().build();
    }

    /** Undo the transfer that brought the person here (steward only, on the sheet-today they arrived): the person is
     *  transferred back to the sheet they came from and leaves this sheet. */
    @PostMapping("/{id}/transfer-undo")
    public ResponseEntity<Void> transferUndo(@PathVariable @Pattern(regexp = ID) String sheet, @PathVariable long id,
                                             HttpSession session) {
        String user = CurrentUser.require(session);
        transfers.undo(sheet, user, id);
        return ResponseEntity.noContent().build();
    }

    /** A save that raced another save of the same person: refused as edited by someone else. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<Void> editedMeanwhile(ObjectOptimisticLockingFailureException e) {
        return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED).build();
    }

    /** A save that raced another to the same name is caught by the store's unique key: refused as in use. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> nameInUse(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
