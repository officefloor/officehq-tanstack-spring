package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/people")
@Validated
public class PersonController {

    public record PersonRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 200) String name, @NotNull Grade grade,
            @Pattern(regexp = "|\\d{1,4}") String terms, LocalDate termsFrom, @Size(max = 200) String contact,
            @Size(max = 1000) String tags) {
    }

    /** The person's own terms as entered: blank (or absent) for none, else a whole number of days, 0 to 9999. */
    static Integer termsOf(String terms) {
        return terms == null || terms.isEmpty() ? null : Integer.valueOf(terms);
    }

    /**
     * An edit: the new values and the version of the person the editor loaded. The grade is recorded
     * from {@code gradeFrom} (blank: the sheet's today).
     */
    public record PersonEditRequest(@NotBlank @Size(max = 100) String user,
            @NotBlank @Size(max = 200) String name, @NotNull Grade grade, @NotNull Long version,
            LocalDate gradeFrom, @Pattern(regexp = "|\\d{1,4}") String terms, LocalDate termsFrom,
            @Size(max = 200) String contact,
            @Size(max = 1000) String tags) {
    }

    /** A grade from the person's row: who sets it, and the grade, recorded from the sheet's today. */
    public record GradeRequest(@NotBlank @Size(max = 100) String user, @NotNull Grade grade) {
    }

    /** A retirement: who retires the person, and from when (blank: the sheet's today). */
    public record RetireRequest(@NotBlank @Size(max = 100) String user, LocalDate from) {
    }

    /** An unretirement: who unretires the person. */
    public record UnretireRequest(@NotBlank @Size(max = 100) String user) {
    }

    /** A past retirement as listed: from its from-date to the day the person was unretired. */
    public record RetirementView(LocalDate from, LocalDate to) {
    }

    /** A hold: who puts it on, from when (blank: the sheet's today) and to when (blank: open-ended). */
    public record HoldRequest(@NotBlank @Size(max = 100) String user, LocalDate from, LocalDate to) {
    }

    /** A flag: who sets it, its reason and the last day it is in force (blank: the sheet's today). */
    public record FlagRequest(@NotBlank @Size(max = 100) String user, @Size(max = 200) String reason,
            LocalDate until) {
    }

    /** An approver: who sets it, and the approver's user name (blank: none). */
    public record ApproverRequest(@NotBlank @Size(max = 100) String user, @Size(max = 100) String approver) {
    }

    /** A grade recorded since the first, as listed: the date it is in force from, and the grade. */
    public record GradeFromView(LocalDate from, Grade grade) {
    }

    /** A hold as listed: its from-date and its to-date (null: open-ended). */
    public record HoldView(LocalDate from, LocalDate to) {
    }

    /** A move: who moves the person, and which way ({@code up} or {@code down}). */
    public record MoveRequest(@NotBlank @Size(max = 100) String user,
            @NotNull @Pattern(regexp = "up|down") String direction) {
    }

    /** An alias: who adds it, and the alias as typed. */
    public record AliasRequest(@NotBlank @Size(max = 100) String user, @Size(max = 200) String alias) {
    }

    /**
     * {@code aliases}: the person's aliases, sorted as names are compared. {@code origin}: the sheet the
     * person was transferred from; null for anyone else.
     */
    public record PersonView(Long id, String name, Grade grade, long version, LocalDate retiredFrom,
            boolean held, List<HoldView> holds, Integer terms, String contact, List<String> aliases,
            boolean clashing, String origin, List<RetirementView> pastRetirements, List<String> tags,
            String flag, String approver, List<GradeFromView> grades) {
        /**
         * The person as listed: with the grade in force on the sheet's today; {@code clashing} when their
         * name or an alias is in use on another sheet of the sheet's tree.
         */
        static PersonView of(Person p, LocalDate today, List<String> aliases, boolean clashing) {
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today), p.getVersion(), p.getRetiredFrom(),
                    p.isHeld(), p.getHolds().stream().map(h -> new HoldView(h.getFrom(), h.getTo())).toList(),
                    p.termsOn(today), p.getContact(), aliases, clashing, p.getOriginSheet(),
                    p.getPastRetirements().stream().map(r -> new RetirementView(r.getFrom(), r.getTo())).toList(),
                    p.getTags(), p.flagOn(today) == null ? "" : p.flagOn(today),
                    p.getApprover() == null ? "" : p.getApprover(),
                    p.getGradesFrom().entrySet().stream().sorted(Map.Entry.comparingByKey())
                            .map(e -> new GradeFromView(e.getKey(), e.getValue())).toList());
        }
    }

    private final PersonService service;
    private final RollupService rollup;
    private final SheetService sheets;
    private final AccessService access;

    public PersonController(PersonService service, RollupService rollup, SheetService sheets, AccessService access) {
        this.access = access;
        this.service = service;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    private PersonView view(String sheet, Person p) {
        return PersonView.of(p, sheets.today(sheet), service.aliases(sheet).getOrDefault(p.getId(), List.of()),
                service.clashing(sheet).contains(p.getId()));
    }

    /** The sheet's people in list order. */
    @GetMapping
    public List<PersonView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        List<Person> list = service.list(sheet);
        LocalDate today = sheets.today(sheet);
        Map<Long, List<String>> aliases = service.aliases(sheet);
        Set<Long> clashing = service.clashing(sheet);
        return list.stream().map(p -> PersonView.of(p, today, aliases.getOrDefault(p.getId(), List.of()),
                clashing.contains(p.getId()))).toList();
    }

    /** Adds a person. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PersonRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.add(sheet, request.user(), request.name(), request.grade(),
                        termsOf(request.terms()), request.termsFrom(), request.contact(), request.tags())));
    }

    /** Edits a person. */
    @PutMapping("/{id}")
    public PersonView update(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid PersonEditRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.update(sheet, request.user(), id, request.version(), request.name(), request.grade(),
                        request.gradeFrom(), termsOf(request.terms()), request.termsFrom(), request.contact(),
                        request.contact() != null, request.tags())));
    }

    /**
     * Gives a person a grade from the sheet's today, exactly as the person form would (keeping their
     * name, terms, contact and tags as the store holds them now).
     */
    @PostMapping("/{id}/grade")
    public PersonView grade(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid GradeRequest request) {
        return view(sheet, rollup.change(sheet, request.user(), () -> {
            Person p = service.get(sheet, id);
            return service.update(sheet, request.user(), id, p.getVersion(), p.getName(), request.grade(), null,
                    p.termsOn(sheets.today(sheet)));
        }));
    }

    /** Retires a person from a date. */
    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid RetireRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.retire(sheet, request.user(), id, request.from())));
    }

    /** Unretires a retired person on the sheet's today. */
    @PostMapping("/{id}/unretire")
    public PersonView unretire(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid UnretireRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.unretire(sheet, request.user(), id)));
    }

    /** Puts a person on hold over a span of dates. */
    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid HoldRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.hold(sheet, request.user(), id, request.from(), request.to())));
    }

    /** Flags a person with a reason until a date (stewards only). */
    @PostMapping("/{id}/flag")
    public PersonView flag(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid FlagRequest request) {
        boolean steward = access.isSteward(sheet, request.user());
        return view(sheet, service.flag(sheet, request.user(), id, request.reason(), request.until(), steward));
    }

    /** Sets a person's approver. */
    @PostMapping("/{id}/approver")
    public PersonView setApprover(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid ApproverRequest request) {
        return view(sheet, service.setApprover(sheet, request.user(), id, request.approver()));
    }

    /** Swaps a person with the one above or below them in the list. */
    @PostMapping("/{id}/move")
    public PersonView move(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid MoveRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.move(sheet, request.user(), id, request.direction().equals("up"))));
    }

    /** Gives a person an alias. */
    @PostMapping("/{id}/aliases")
    public PersonView addAlias(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @RequestBody @Valid AliasRequest request) {
        return view(sheet, rollup.change(sheet, request.user(),
                () -> service.addAlias(sheet, request.user(), id, request.alias())));
    }
}
