package net.officefloor.hq.app.person;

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
import java.util.Set;
import net.officefloor.hq.app.person.PersonService.Statements;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statement.Statement;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The people kept on a sheet: listing, adding and editing them. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/people")
public class PersonController {

    /** A person as the screen shows them, with how many statements were taken for them and the last
     *  one's due-total (null when none, or n/a) and date (null when none). */
    public record PersonView(long id, String name, String grade, List<GradeView> grades, long version, int statementCount,
            String statedTotal, LocalDate statementDate, boolean retired, LocalDate retiredFrom,
            List<RetirementView> retirements, boolean held, List<HoldView> holds, List<Long> patronIds, boolean watched, Integer terms, String contact,
            List<String> aliases, boolean clashing, String origin, List<String> tags, List<SnapshotView> snapshots,
            List<StatementLineView> statementLines, String flagReason, LocalDate flagUntil, String approver) {
        static PersonView of(Person p, LocalDate today, Statements s, List<Long> patronIds, boolean watched,
                List<String> aliases, boolean clashing) {
            Statement last = s.last();
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today),
                    p.getGrades().stream().map(GradeView::of).toList(), p.getVersion(), s.count(),
                    last == null || last.getDueTotal() == null ? null : last.getDueTotal().setScale(2).toPlainString(),
                    last == null ? null : last.getTakenOn(), p.isRetired(), p.getRetiredFrom(),
                    p.getRetirements().stream().map(RetirementView::of).toList(), p.isHeld(), p.getHolds().stream().map(HoldView::of).toList(), patronIds, watched, p.termsOn(today), p.getContact(),
                    aliases, clashing, p.getTransferredFrom(),
                    p.getTags().isEmpty() ? List.of() : List.of(p.getTags().split(",")),
                    p.getSnapshots().stream().map(SnapshotView::of).toList(),
                    // In the order taken.
                    s.all().stream().map(StatementLineView::of).toList(),
                    p.getFlagReason(), p.getFlagUntil(), p.getApprover());
        }

        static PersonView of(Person p, LocalDate today) {
            return of(p, today, Statements.NONE, List.of(), false, List.of(), false);
        }
    }

    /** A grade the person was given, from its from-date (null: from the beginning of time). */
    public record GradeView(String grade, LocalDate from) {
        static GradeView of(PersonGrade g) {
            return new GradeView(g.getGrade(), g.getFromDate());
        }
    }

    /** A hold on the person, from its from-date to its to-date (null: no end). */
    public record HoldView(LocalDate from, LocalDate to) {
        static HoldView of(PersonHold h) {
            return new HoldView(h.getFromDate(), h.getToDate());
        }
    }

    /** A past retirement of the person, from its from-date to the day they were unretired. */
    public record RetirementView(LocalDate from, LocalDate to) {
        static RetirementView of(PersonRetirement r) {
            return new RetirementView(r.getFromDate(), r.getToDate());
        }
    }

    /** A snapshot line of the person: the day being left and their due-total then (null: n/a). */
    public record SnapshotView(LocalDate day, String dueTotal) {
        static SnapshotView of(PersonSnapshot s) {
            return new SnapshotView(s.getDayLeft(),
                    s.getDueTotal() == null ? null : s.getDueTotal().setScale(2).toPlainString());
        }
    }

    /** A statement still standing for the person (their own or carried): its date and due-total
     *  (null: n/a). Listed oldest first, by date, then in the order taken. */
    public record StatementLineView(LocalDate date, String dueTotal) {
        static StatementLineView of(Statement s) {
            return new StatementLineView(s.getTakenOn(),
                    s.getDueTotal() == null ? null : s.getDueTotal().setScale(2).toPlainString());
        }
    }

    /** The dates of a new hold: from (blank: the sheet's today) and to (blank: no end). */
    public record HoldRequest(LocalDate from, LocalDate to) {}

    /** A name is required (blank is refused); the grade is one of the sheet's grades, given from the
     *  from-date (blank: the sheet's today; ignored when adding: a first grade applies from the
     *  beginning of time). Terms are the person's own, a whole number of days (null: none). */
    public record PersonRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            LocalDate gradeFrom,
            @Min(0) @Max(36500) Integer terms,
            LocalDate termsFrom,
            @Size(max = 200) String contact,
            @Size(max = 900) @Pattern(regexp = "[^\\r\\n]*") String tags,
            Long version) {}

    /** The people selected for a bulk grade, by id, the grade to give them and its from-date
     *  (blank: the sheet's today). */
    public record BulkGradeRequest(
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            LocalDate from) {}

    /** How many of the selected people a bulk grade changed. */
    public record BulkGradeResult(int changed) {}

    /** The people selected for a bulk retire, by id, and the date to retire them from (blank: the
     *  sheet's today). */
    public record BulkRetireRequest(
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            LocalDate date) {}

    /** How many of the selected people a bulk retire retired. */
    public record BulkRetireResult(int retired) {}

    /** The people selected for a bulk hold, by id, and the hold's dates: from (blank: the sheet's
     *  today) and to (blank: no end). */
    public record BulkHoldRequest(
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            LocalDate from,
            LocalDate to) {}

    /** How many of the selected people a bulk hold held. */
    public record BulkHoldResult(int held) {}

    /** The person to name as a patron. */
    public record PatronRequest(@NotNull Long patronId) {}

    /** The person to merge this one into. */
    public record MergeRequest(@NotNull Long intoId) {}

    /** The id of the sheet to transfer the person to. */
    public record TransferRequest(@Size(max = 200) String toSheetId) {}

    /** Another name for the person to go by; blank is refused. */
    public record AliasRequest(@NotBlank @Size(max = 200) String alias) {}

    /** Whether the signed-in user is to watch the person (true) or stop watching (false). */
    public record MoveRequest(@NotNull @Pattern(regexp = "up|down") String direction) {}

    public record WatchRequest(@NotNull Boolean on) {}

    /** The approver named on a person: a single user name, no spaces (blank: none). */
    public record ApproverRequest(@Size(max = 100) @Pattern(regexp = "\\s*\\S*\\s*") String user) {}

    /** A steward's flag: its reason (blank is refused) and the last day it is in force (blank: the
     *  sheet's today). */
    public record FlagRequest(@Size(max = 200) @Pattern(regexp = "[^\\r\\n]*") String reason, LocalDate until) {}

    /** The date to retire from; blank takes the sheet's today. */
    public record RetireRequest(LocalDate date) {}

    private final PersonService service;
    private final SheetService sheets;
    private final BulkGradeService bulkGrade;
    private final BulkRetireService bulkRetire;
    private final BulkHoldService bulkHold;
    private final PersonMergeService merges;
    private final PersonTransferService transfers;
    private final ImportPeopleService imports;

    /** The import box: lines of name,grade,terms,contact, one person per line. */
    public record ImportRequest(@NotNull @Size(max = 200000) String text) {}

    public PersonController(PersonService service, SheetService sheets, BulkGradeService bulkGrade,
            BulkRetireService bulkRetire, PersonMergeService merges, PersonTransferService transfers,
            ImportPeopleService imports, BulkHoldService bulkHold) {
        this.bulkRetire = bulkRetire;
        this.bulkHold = bulkHold;
        this.imports = imports;
        this.transfers = transfers;
        this.merges = merges;
        this.service = service;
        this.sheets = sheets;
        this.bulkGrade = bulkGrade;
    }

    /** Gives each selected person the grade from the from-date, in list order, as the person form
     *  would. A viewer goes through with nothing changed (every selected person refused); anyone on
     *  an archived sheet is refused (409) with nothing changed. */
    @net.officefloor.hq.app.role.ViewerPasses
    @PostMapping("/grade")
    public BulkGradeResult gradeAll(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid BulkGradeRequest body) {
        return new BulkGradeResult(bulkGrade.grade(sheetId, user.trim(), body.ids(), body.grade(), body.from()));
    }

    /** Retires each selected person from the date, in list order, as the row's retire would. A
     *  viewer goes through with nothing changed (every selected person refused); anyone on an
     *  archived sheet is refused (409) with nothing changed. */
    @net.officefloor.hq.app.role.ViewerPasses
    @PostMapping("/retire")
    public BulkRetireResult retireAll(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid BulkRetireRequest body) {
        return new BulkRetireResult(bulkRetire.retire(sheetId, user.trim(), body.ids(), body.date()));
    }

    /** Holds each selected person from the from-date to the to-date, in list order, as the row's
     *  hold would. A viewer goes through with nothing changed (every selected person refused);
     *  anyone on an archived sheet is refused (409) with nothing changed. */
    @net.officefloor.hq.app.role.ViewerPasses
    @PostMapping("/hold")
    public BulkHoldResult holdAll(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid BulkHoldRequest body) {
        return new BulkHoldResult(bulkHold.hold(sheetId, user.trim(), body.ids(), body.from(), body.to()));
    }

    /** Adds a person per imported line, in order, as the person form would (or updates the person on
     *  the sheet the line names), or changes none when any line is refused. */
    @PostMapping("/import")
    public ImportPeopleService.Result importPeople(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ImportRequest body) {
        return imports.importPeople(sheetId, user.trim(), body.text());
    }

    @GetMapping
    public List<PersonView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        String by = user.trim();
        Map<Long, Statements> statements = service.statements(sheetId, by);
        Map<Long, List<Long>> patrons = service.patrons(sheetId, by);
        Set<Long> watched = service.watched(sheetId, by);
        Map<Long, List<String>> aliases = service.aliases(sheetId, by);
        Set<Long> clashing = service.clashing(sheetId, by);
        List<Person> people = service.list(sheetId, by);
        LocalDate today = sheets.today(sheetId, by);
        return people.stream()
                .map(p -> PersonView.of(p, today, statements.getOrDefault(p.getId(), Statements.NONE),
                        patrons.getOrDefault(p.getId(), List.of()), watched.contains(p.getId()),
                        aliases.getOrDefault(p.getId(), List.of()), clashing.contains(p.getId())))
                .toList();
    }

    @PostMapping
    public PersonView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PersonRequest body) {
        Person saved = service.add(sheetId, user.trim(), body.name(), body.grade(), body.terms(), body.contact(), body.tags());
        return PersonView.of(saved, sheets.today(sheetId, user.trim()));
    }

    @PutMapping("/{id}")
    public PersonView update(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PersonRequest body) {
        Person saved = service.update(sheetId, user.trim(), id, body.name(), body.grade(), body.gradeFrom(),
                body.terms(), body.termsFrom(), body.contact(), body.tags(), body.version());
        return view(sheetId, user.trim(), saved);
    }

    /** The grade chosen on the person's row, recorded from the sheet's today, and the version of the
     *  person the row shows (null: any). */
    public record GradeRequest(@NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade, Long version) {}

    /** Records the grade from the sheet's today as the person form would. */
    @PostMapping("/{id}/grade")
    public PersonView grade(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid GradeRequest body) {
        Person saved = service.grade(sheetId, user.trim(), id, body.grade(), body.version());
        return view(sheetId, user.trim(), saved);
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody(required = false) RetireRequest body) {
        Person saved = service.retire(sheetId, user.trim(), id, body == null ? null : body.date());
        return view(sheetId, user.trim(), saved);
    }

    /** Unretires a retired person on the sheet's today; anyone not retired is refused (409). */
    @PostMapping("/{id}/unretire")
    public PersonView unretire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        Person saved = service.unretire(sheetId, user.trim(), id);
        return view(sheetId, user.trim(), saved);
    }

    @PostMapping("/{id}/hold")
    public PersonView hold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody(required = false) HoldRequest body) {
        Person saved = service.hold(sheetId, user.trim(), id, body == null ? null : body.from(),
                body == null ? null : body.to());
        return view(sheetId, user.trim(), saved);
    }

    @PostMapping("/{id}/patrons")
    public PersonView addPatron(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PatronRequest body) {
        Person saved = service.addPatron(sheetId, user.trim(), id, body.patronId());
        return view(sheetId, user.trim(), saved);
    }

    @PostMapping("/{id}/aliases")
    public PersonView addAlias(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid AliasRequest body) {
        Person saved = service.addAlias(sheetId, user.trim(), id, body.alias());
        return view(sheetId, user.trim(), saved);
    }

    /** A steward merges the person into another; returns the other. */
    @PostMapping("/{id}/merge")
    public PersonView merge(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid MergeRequest body) {
        Person saved = merges.merge(sheetId, user.trim(), id, body.intoId());
        return view(sheetId, user.trim(), saved);
    }

    /** The steward who made the last merge into the person undoes it on the same sheet-today; returns
     *  the person merged, back on the sheet. */
    @PostMapping("/{id}/merge-undo")
    public PersonView mergeUndo(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        Person back = merges.undo(sheetId, user.trim(), id);
        return view(sheetId, user.trim(), back);
    }

    /** A steward transfers the person to another sheet by id; returns them as they are there. */
    @PostMapping("/{id}/transfer")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void transfer(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid TransferRequest body) {
        transfers.transfer(sheetId, user.trim(), id, body.toSheetId());
    }

    /** A steward undoes the person's transfer to this sheet on the day they arrived. */
    @PostMapping("/{id}/transfer-undo")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void transferUndo(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        transfers.undo(sheetId, user.trim(), id);
    }

    /** Swaps the person with the one above (up) or below (down) them in the list; the top person
     *  cannot move up nor the bottom one down (409). */
    @PostMapping("/{id}/move")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void move(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid MoveRequest body) {
        service.move(sheetId, user.trim(), id, body.direction().equals("up"));
    }

    @PostMapping("/{id}/watch")
    public PersonView watch(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid WatchRequest body) {
        Person saved = service.watch(sheetId, user.trim(), id, body.on());
        return view(sheetId, user.trim(), saved);
    }

    /** A steward flags the person with a reason until a date; anyone else (409) or a blank reason
     *  (400) is refused, writing nothing. */
    @PostMapping("/{id}/flag")
    public PersonView flag(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid FlagRequest body) {
        Person saved = service.flag(sheetId, user.trim(), id, body.reason(), body.until());
        return view(sheetId, user.trim(), saved);
    }

    /** Names the user who may approve or reject the person's PENDING claims as a steward may
     *  (blank: none). */
    @PostMapping("/{id}/approver")
    public PersonView approver(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid ApproverRequest body) {
        Person saved = service.setApprover(sheetId, user.trim(), id, body.user());
        return view(sheetId, user.trim(), saved);
    }

    private PersonView view(String sheetId, String by, Person p) {
        return PersonView.of(p, sheets.today(sheetId, by), service.statements(sheetId, by).getOrDefault(p.getId(), Statements.NONE),
                service.patrons(sheetId, by).getOrDefault(p.getId(), List.of()),
                service.watched(sheetId, by).contains(p.getId()),
                service.aliases(sheetId, by).getOrDefault(p.getId(), List.of()),
                service.clashing(sheetId, by).contains(p.getId()));
    }
}
