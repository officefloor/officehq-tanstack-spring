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
import net.officefloor.hq.app.settings.ViewerCounts;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The people on a sheet. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/people")
@Validated
public class PersonController {

    /** A person as the screen shows it: grade is the one in force on the sheet's today, grades all
     *  the dated ones; retiredFrom is null when the person is not retired; origin is the sheet the
     *  person was transferred here from (null when they were not); terms is the person's own terms in
     *  force on the sheet's today, baseTerms those from the beginning of time and datedTerms the
     *  dated ones. */
    public record PersonView(long id, String name, String grade, List<GradeView> grades, long version,
            boolean retired, LocalDate retiredFrom, boolean held, List<HoldView> holds, Integer terms,
            String contact, List<String> aliases, boolean clashing, String origin,
            List<RetirementView> pastRetirements, String tags, Integer baseTerms, List<TermsView> datedTerms,
            String flag, String approver) {
        /** The person as shown on the sheet's today: with the grade in force then. */
        static PersonView of(Person p, LocalDate today, boolean clashing) {
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today),
                    p.getGrades().stream().map(g -> new GradeView(g.getFrom(), g.getGrade())).toList(), p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.isHeld(),
                    p.getHolds().stream().map(h -> new HoldView(h.getFrom(), h.getTo())).toList(), p.termsOn(today), p.getContact(),
                    p.getAliases(), clashing, p.getOriginSheetId(),
                    p.getPastRetirements().stream().map(r -> new RetirementView(r.getFrom(), r.getTo())).toList(),
                    p.getTags() == null ? "" : p.getTags(), p.getTerms(),
                    p.getDatedTerms().stream().map(t -> new TermsView(t.getFrom(), t.getTerms())).toList(),
                    p.flagShownOn(today), p.getApprover() == null ? "" : p.getApprover());
        }
    }

    /** One of a person's dated own terms: in force from its from-date (null terms: none of their own). */
    public record TermsView(LocalDate from, Integer terms) {
    }

    /** A past retirement: from its from-date to the day the person was unretired. */
    public record RetirementView(LocalDate from, LocalDate to) {
    }

    /** One of a person's grades: in force from its from-date (null: from the beginning of time). */
    public record GradeView(LocalDate from, String grade) {
    }

    /** A person as the form submits it: a name (required), a grade, A, B or C, and their own terms
     *  (whole days, 0 or more; null for none) and a contact (blank or null for none). */
    public record PersonRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @Min(0) @Max(36500) Integer terms,
            @Size(max = 200) String contact,
            @Size(max = 1000) String tags,
            LocalDate termsFrom) {
    }

    /** An edit of a person: its new values, the date its grade applies from (blank for the sheet's
     *  today), the date its terms apply from (blank: from the beginning of time) and the version of
     *  the person the editor loaded. */
    public record PersonEditRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            LocalDate gradeFrom,
            @NotNull Long version,
            @Min(0) @Max(36500) Integer terms,
            @Size(max = 200) String contact,
            @Size(max = 1000) String tags,
            LocalDate termsFrom) {
    }

    /** A grade from the person's row: the grade (A, B or C), from the sheet's today, and the
     *  version of the person the row shows. */
    public record InlineGradeRequest(
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @NotNull Long version) {
    }

    /** One of a person's holds, inclusive: from its from-date (null: the beginning of time) to its
     *  to-date (null: open-ended). */
    public record HoldView(LocalDate from, LocalDate to) {
    }

    /** A hold: its from-date (blank for the sheet's today) and its to-date (blank: open-ended). */
    public record HoldRequest(LocalDate from, LocalDate to) {
    }

    /** A flag: its reason (required) and the date it is in force until (blank for the sheet's today). */
    public record FlagRequest(@Size(max = 200) String reason, LocalDate until) {
    }

    /** An alias to add: another name the person goes by (required). */
    public record AliasRequest(@Size(max = 200) String alias) {
    }

    /** An approver: the user name who may approve or reject the person's PENDING claims (blank: none). */
    public record ApproverRequest(@Size(max = 200) String user) {
    }

    /** A retirement: the date the person is retired from (blank for the sheet's today). */
    public record RetireRequest(LocalDate from) {
    }

    /** A bulk grade: the selected people, the grade they get and the date it applies from
     *  (blank for the sheet's today). */
    public record BulkGradeRequest(
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            LocalDate from) {
    }

    /** How a bulk grade went: how many people were given the grade. */
    public record BulkGradeView(int graded) {
    }

    /** A grade merge: the grade merged and the grade its people are given. */
    public record GradeMergeRequest(
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String from,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String into) {
    }

    /** How a grade merge went: how many people were given the other grade. */
    public record GradeMergeView(int merged) {
    }

    /** A bulk retirement: the selected people and the date they are retired from (blank for the sheet's today). */
    public record BulkRetireRequest(
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            LocalDate from) {
    }

    /** How a bulk retirement went: how many people were retired. */
    public record BulkRetireView(int retired) {
    }

    /** A bulk hold: the selected people, the hold's from-date (blank for the sheet's today) and its
     *  to-date (blank: open-ended). */
    public record BulkHoldRequest(
            @NotNull @Size(max = 10000) List<@NotNull Long> ids,
            LocalDate from,
            LocalDate to) {
    }

    /** How a bulk hold went: how many people were held. */
    public record BulkHoldView(int held) {
    }

    /** A merge: the id of the person the merged one is merged into. */
    public record MergeRequest(@NotNull Long intoId) {
    }

    /** A transfer: the id of the sheet the person goes to. */
    public record TransferRequest(@Size(max = 200) String toSheet) {
    }

    private final PersonService service;
    private final MergeService merges;
    private final TransferService transfers;

    public PersonController(PersonService service, MergeService merges, TransferService transfers) {
        this.service = service;
        this.merges = merges;
        this.transfers = transfers;
    }

    @GetMapping
    public List<PersonView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        List<Person> people = service.list(sheetId, userOf(user));
        LocalDate today = service.today(sheetId, userOf(user));
        java.util.Set<Long> clashing = service.clashing(sheetId, people);
        return people.stream().map(p -> PersonView.of(p, today, clashing.contains(p.getId()))).toList();
    }

    @PostMapping
    public PersonView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PersonRequest request) {
        return view(sheetId, user, service.add(sheetId, userOf(user), request.name(), request.grade(), request.terms(),
                request.termsFrom(), request.contact(), request.tags()));
    }

    /** An import of people: lines of name,grade,terms,contact. */
    public record ImportRequest(@Size(max = 1_000_000) String text) {
    }

    /** How an import went: how many people it added and how many it updated. */
    public record ImportView(int added, int updated) {
    }

    /** Add a person per pasted line, all or none, each as the person form would. */
    @PostMapping("/import")
    public ImportView importPeople(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid ImportRequest request) {
        PersonService.ImportResult result = service.importPeople(sheetId, userOf(user), request.text());
        return new ImportView(result.added(), result.updated());
    }

    @PutMapping("/{id}")
    public PersonView update(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PersonEditRequest request) {
        return view(sheetId, user, service.update(sheetId, userOf(user), id, request.version(), request.name(),
                request.grade(), request.gradeFrom(), request.terms(), request.termsFrom(), request.contact(),
                request.tags()));
    }

    /** Give the person a grade from the sheet's today from their row, exactly as the person form would. */
    @PostMapping("/{id}/grade")
    public PersonView grade(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid InlineGradeRequest request) {
        return view(sheetId, user, service.grade(sheetId, userOf(user), id, request.version(), request.grade()));
    }

    /** Give the selected people a grade from a date, in list order, each exactly as the person form would. */
    @ViewerCounts
    @PostMapping("/bulk-grade")
    public BulkGradeView bulkGrade(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid BulkGradeRequest request) {
        return new BulkGradeView(service.bulkGrade(sheetId, userOf(user), request.ids(), request.grade(), request.from()));
    }

    /** A steward merges a grade into another: its people are given the other from the sheet's today. */
    @PostMapping("/merge-grade")
    public GradeMergeView mergeGrade(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid GradeMergeRequest request) {
        return new GradeMergeView(service.mergeGrade(sheetId, userOf(user), request.from(), request.into()));
    }

    /** Retire the selected people from a date, in list order, each exactly as the row's retire would. */
    @ViewerCounts
    @PostMapping("/bulk-retire")
    public BulkRetireView bulkRetire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid BulkRetireRequest request) {
        return new BulkRetireView(service.bulkRetire(sheetId, userOf(user), request.ids(), request.from()));
    }

    /** Hold the selected people from a date to a date, in list order, each exactly as the row's hold would. */
    @ViewerCounts
    @PostMapping("/bulk-hold")
    public BulkHoldView bulkHold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid BulkHoldRequest request) {
        return new BulkHoldView(service.bulkHold(sheetId, userOf(user), request.ids(), request.from(), request.to()));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody RetireRequest request) {
        return view(sheetId, user, service.retire(sheetId, userOf(user), id, request.from()));
    }

    /** Unretire a retired person on the sheet's today; refused (409) when they are not retired. */
    @PostMapping("/{id}/unretire")
    public PersonView unretire(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return view(sheetId, user, service.unretire(sheetId, userOf(user), id));
    }

    /** Give the person an alias; refused when blank (422) or already a name or alias on the sheet (409). */
    @PostMapping("/{id}/aliases")
    public PersonView addAlias(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid AliasRequest request) {
        return view(sheetId, user, service.addAlias(sheetId, userOf(user), id, request.alias()));
    }

    /** Set the person's approver (blank: none). */
    @PostMapping("/{id}/approver")
    public PersonView setApprover(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid ApproverRequest request) {
        return view(sheetId, user, service.setApprover(sheetId, userOf(user), id, request.user()));
    }

    /** A steward merges the person into another; refused for anyone else (403), the same person or
     *  either of them retired (409). Returns the person merged into. */
    @PostMapping("/{id}/merge")
    public PersonView merge(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid MergeRequest request) {
        return view(sheetId, user, merges.merge(sheetId, userOf(user), id, request.intoId()));
    }

    /** The steward who made the last merge into the person undoes it, on the sheet-today it was made;
     *  refused for anyone else (403), a person with no merge to undo, or any later day (409). */
    @PostMapping("/{id}/merge-undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mergeUndo(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        merges.undo(sheetId, userOf(user), id);
    }

    /** A steward transfers the person to another sheet; refused for anyone else (403), a blank or
     *  malformed sheet id (422), this sheet's own id, a retired person, or a name, alias or contact
     *  already on the other sheet (409). */
    @PostMapping("/{id}/transfer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transfer(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid TransferRequest request) {
        transfers.transfer(sheetId, userOf(user), id, request.toSheet());
    }

    /** A steward undoes the transfer that brought the person here, on the sheet-today they arrived;
     *  refused for anyone else (403), a person who did not arrive by transfer, any later day, or a
     *  transfer back that is refused (409). */
    @PostMapping("/{id}/transfer-undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transferUndo(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        transfers.undo(sheetId, userOf(user), id);
    }

    /** Move the person one place up or down the list; refused (422) past the top or the bottom. */
    @PostMapping("/{id}/move-{direction:up|down}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @PathVariable String direction,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        service.move(sheetId, userOf(user), id, "up".equals(direction));
    }

    /** Put a hold on the person; refused (400) when it ends before it starts. */
    @PostMapping("/{id}/hold")
    public PersonView hold(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody HoldRequest request) {
        return view(sheetId, user, service.hold(sheetId, userOf(user), id, request.from(), request.to()));
    }

    /** A steward flags the person; refused (403) for anyone else, (422) for a blank reason. */
    @PostMapping("/{id}/flag")
    public PersonView flag(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long id,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid FlagRequest request) {
        return view(sheetId, user, service.flag(sheetId, userOf(user), id, request.reason(), request.until()));
    }

    private PersonView view(String sheetId, String user, Person person) {
        return PersonView.of(person, service.today(sheetId, userOf(user)),
                service.clashing(sheetId, List.of(person)).contains(person.getId()));
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
