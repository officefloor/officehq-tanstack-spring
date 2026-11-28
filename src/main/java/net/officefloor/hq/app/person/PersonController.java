package net.officefloor.hq.app.person;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.role.ViewerGoesThrough;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheet}/people")
@Validated
public class PersonController {

    /** One grade a person has been given, from its from-date (null: from the beginning of time). */
    public record GradeView(String grade, LocalDate from) {
    }

    /** Terms a person has been given from a from-date (null terms: none). */
    public record TermsView(Integer terms, LocalDate from) {
    }

    /** One hold on a person, from its from-date to its to-date (null: open-ended). */
    public record HoldView(LocalDate from, LocalDate to) {
    }

    /** One past retirement of a person, from its from-date to the day they were unretired. */
    public record RetirementView(LocalDate from, LocalDate to) {
    }

    /** The unretire form: who is acting. */
    public record UnretireForm(@NotBlank @Size(max = 100) String by) {
    }

    /** A person; {@code grade} is the grade in force on the sheet's today, {@code grades} every one recorded;
     *  {@code terms} are their own terms in force on the sheet's today, {@code baseTerms} those from the
     *  beginning of time and {@code datedTerms} those recorded from a from-date. */
    public record PersonView(Long id, String name, String grade, long version, boolean retired,
            LocalDate retiredFrom, boolean retiredNow, boolean held, List<HoldView> holds, List<Long> patronIds,
            List<GradeView> grades, Integer terms, String contact, List<String> aliases, boolean clashing,
            String origin, List<RetirementView> pastRetirements, String tags, List<String> snapshots,
            Integer baseTerms, List<TermsView> datedTerms, String flagShown, String flagReason,
            LocalDate flagUntil, String approver) {
        static PersonView of(Person p, List<Long> patronIds, LocalDate today, boolean clashing,
                List<String> snapshots) {
            return new PersonView(p.getId(), p.getName(), p.gradeOn(today), p.getVersion(), p.isRetired(),
                    p.getRetiredFrom(), p.retiredOn(today), p.isHeld(),
                    p.getHolds().stream().map(h -> new HoldView(h.getFromDate(), h.getToDate())).toList(), patronIds,
                    p.getGrades().stream().map(g -> new GradeView(g.getGrade(), g.getFromDate())).toList(),
                    p.termsOn(today), p.getContact(), p.getAliases(), clashing, p.getOriginSheet(),
                    p.getPastRetirements().stream().map(r -> new RetirementView(r.getFromDate(), r.getToDate()))
                            .toList(), p.getTags(), snapshots, p.getTerms(),
                    p.getDatedTerms().stream().map(t -> new TermsView(t.getTerms(), t.getFromDate())).toList(),
                    p.flagShownOn(today), p.getFlagReason(), p.getFlagUntil(),
                    p.getApprover() == null ? "" : p.getApprover());
        }
    }

    /** The patron form: the id of the person named as patron, and who is acting. */
    public record PatronForm(@NotNull Long patronId, @NotBlank @Size(max = 100) String by) {
    }

    /**
     * The person form: a name (required), a grade, one of the sheet's grades, and the date the grade applies
     * from (blank takes the sheet's today; ignored on an add, whose grade applies from the beginning of
     * time). An edit also carries the version of the person its editor loaded (required for an edit,
     * ignored on an add). Terms are the person's own terms: a whole number of days, 0 to 36500, or blank
     * for none; the terms from-date (blank: from the beginning of time; ignored on an add) is the date
     * they apply from.
     */
    public record PersonForm(
            @NotBlank @Size(max = 200) String name,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade,
            @Size(max = 20) String gradeFrom,
            @Size(max = 20) String terms,
            @Size(max = 20) String termsFrom,
            @Size(max = 200) String contact,
            @Size(max = 1000) String tags,
            @NotBlank @Size(max = 100) String by,
            Long version) {

        @AssertTrue(message = "terms must be 0 to 36500 days, or blank")
        public boolean isTermsValid() {
            return terms == null || terms.isBlank()
                    || (terms.trim().matches("\\d{1,5}") && Integer.parseInt(terms.trim()) <= 36500);
        }

        Integer termsValue() {
            return terms == null || terms.isBlank() ? null : Integer.valueOf(terms.trim());
        }

        /** The contact, trimmed and lower-cased; null when blank (none). */
        String contactValue() {
            return contact == null || contact.isBlank() ? null : contact.trim().toLowerCase(java.util.Locale.ROOT);
        }

        /** The tags: each trimmed and lower-cased, blanks and repeats dropped, sorted, comma separated; none: null. */
        String tagsValue() {
            if (tags == null) {
                return null;
            }
            List<String> each = java.util.Arrays.stream(tags.split(",")).map(t -> t.trim().toLowerCase(java.util.Locale.ROOT))
                    .filter(t -> !t.isEmpty()).distinct().sorted().toList();
            if (each.stream().anyMatch(t -> t.length() > 200)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a tag is at most 200 characters");
            }
            return each.isEmpty() ? null : String.join(",", each);
        }

        LocalDate termsFromValue() {
            if (termsFrom == null || termsFrom.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(termsFrom.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "termsFrom must be yyyy-mm-dd");
            }
        }

        LocalDate gradeFromValue() {
            if (gradeFrom == null || gradeFrom.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(gradeFrom.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "gradeFrom must be yyyy-mm-dd");
            }
        }
    }

    /** The merge form: the id of the person to merge into, and who is acting. */
    public record MergeForm(Long intoId, @NotBlank @Size(max = 100) String by) {
    }

    /** The merge-undo form: who is acting. */
    public record MergeUndoForm(@NotBlank @Size(max = 100) String by) {
    }

    /** The transfer-undo form: who is acting. */
    public record TransferUndoForm(@NotBlank @Size(max = 100) String by) {
    }

    /** The transfer form: the id of the sheet to transfer the person to, and who is acting. */
    public record TransferForm(@Size(max = 100) String toSheet, @NotBlank @Size(max = 100) String by) {
    }

    /** The alias form: the alias (blank is refused) and who is acting. */
    public record AliasForm(@Size(max = 200) String alias, @NotBlank @Size(max = 100) String by) {
    }

    /** The retire form: the date the person is retired from (blank takes the sheet's today). */
    public record RetireForm(@Size(max = 20) String from, @NotBlank @Size(max = 100) String by) {

        LocalDate fromValue() {
            if (from == null || from.isBlank()) {
                return null;
            }
            try {
                return LocalDate.parse(from.trim());
            } catch (DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must be yyyy-mm-dd");
            }
        }
    }

    /** The move form: the direction, up or down, and who is acting. */
    public record MoveForm(@NotNull @Pattern(regexp = "up|down") String direction,
            @NotBlank @Size(max = 100) String by) {
    }

    /** The hold form: the from-date (blank takes the sheet's today) and an optional to-date. */
    public record HoldForm(@Size(max = 20) String from, @Size(max = 20) String to,
            @NotBlank @Size(max = 100) String by) {

        LocalDate fromValue() {
            return date(from, "from");
        }

        LocalDate toValue() {
            return date(to, "to");
        }
    }

    /** The flag form: a reason (required), the date it lasts until (blank: the sheet's today) and who acts. */
    public record FlagForm(@Size(max = 200) String reason, @Size(max = 20) String until,
            @NotBlank @Size(max = 100) String by) {

        LocalDate untilValue() {
            return date(until, "until");
        }
    }

    /** The approver form: the user name of the approver (required) and who acts. */
    public record ApproverForm(@Size(max = 100) String user, @NotBlank @Size(max = 100) String by) {
    }

    private static LocalDate date(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be yyyy-mm-dd");
        }
    }

    /** The bulk grade form: the people selected, the grade, its from-date (blank: the sheet's today) and who acts. */
    public record BulkGradeForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids,
            @NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade, @Size(max = 20) String from,
            @NotBlank @Size(max = 100) String by) {

        LocalDate fromValue() {
            return date(from, "from");
        }
    }

    /** The inline grade form: the grade, the version of the person the row loaded, and who acts. */
    public record InlineGradeForm(@NotNull @Pattern(regexp = "[A-Z]{1,3}") String grade, @NotNull Long version,
            @NotBlank @Size(max = 100) String by) {
    }

    /** What a bulk grade did: how many people it changed. */
    public record BulkGradeResult(int graded) {
    }

    /** The bulk retire form: the selected people's ids, a from-date (blank: the sheet's today) and who acts. */
    public record BulkRetireForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 20) String from,
            @NotBlank @Size(max = 100) String by) {

        LocalDate fromValue() {
            return date(from, "from");
        }
    }

    /** What a bulk retire did: how many people it retired. */
    public record BulkRetireResult(int retired) {
    }

    /** The bulk hold form: the selected people's ids, a from-date (blank: the sheet's today), an optional to-date and who acts. */
    public record BulkHoldForm(@NotNull @Size(max = 10000) List<@NotNull Long> ids, @Size(max = 20) String from,
            @Size(max = 20) String to, @NotBlank @Size(max = 100) String by) {

        LocalDate fromValue() {
            return date(from, "from");
        }

        LocalDate toValue() {
            return date(to, "to");
        }
    }

    /** What a bulk hold did: how many people it held. */
    public record BulkHoldResult(int held) {
    }

    private final PersonService service;
    private final PersonBulkService bulk;
    private final PersonMergeService merges;
    private final PersonTransferService transfers;

    public PersonController(PersonService service, PersonBulkService bulk, PersonMergeService merges,
            PersonTransferService transfers) {
        this.transfers = transfers;
        this.service = service;
        this.bulk = bulk;
        this.merges = merges;
    }

    /** Give the selected people a grade from a from-date together, in list order, as each one's form would. */
    @ViewerGoesThrough
    @PostMapping("/bulk-grade")
    public BulkGradeResult bulkGrade(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkGradeForm body) {
        LocalDate from = body.fromValue();
        return new BulkGradeResult(bulk.grade(sheet.trim(), body.ids(), body.grade(), from, body.by().trim()));
    }

    /** Retire the selected people from a date together, in list order, as each one's retire would. */
    @ViewerGoesThrough
    @PostMapping("/bulk-retire")
    public BulkRetireResult bulkRetire(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkRetireForm body) {
        LocalDate from = body.fromValue();
        return new BulkRetireResult(bulk.retire(sheet.trim(), body.ids(), from, body.by().trim()));
    }

    /** Hold the selected people from a date to an optional to-date together, in list order, as each row's hold would. */
    @ViewerGoesThrough
    @PostMapping("/bulk-hold")
    public BulkHoldResult bulkHold(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody BulkHoldForm body) {
        LocalDate from = body.fromValue();
        LocalDate to = body.toValue();
        return new BulkHoldResult(bulk.hold(sheet.trim(), body.ids(), from, to, body.by().trim()));
    }

    @GetMapping
    public List<PersonView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        String id = sheet.trim();
        List<Person> all = service.list(id);
        Map<Long, List<Long>> patrons = service.patronIds(all);
        LocalDate today = service.today(id);
        java.util.Set<String> treeNames = service.treeNames(id);
        Map<Long, List<String>> snapshots = service.snapshotLines(all);
        return all.stream().map(p -> PersonView.of(p, patrons.getOrDefault(p.getId(), List.of()), today,
                PersonService.clashing(p, treeNames), snapshots.getOrDefault(p.getId(), List.of()))).toList();
    }

    /** Compare two snapshot dates (yyyy-mm-dd; a blank to-date: the due-totals now), one line per person. */
    @GetMapping("/snapshot-compare")
    public List<String> snapshotCompare(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        return service.compareSnapshots(sheet.trim(), dateParam(from), dateParam(to));
    }

    private static LocalDate dateParam(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bad date");
        }
    }

    @PostMapping
    public PersonView add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @Valid @RequestBody PersonForm body) {
        return view(service.add(sheet.trim(), body.name().trim(), body.grade(), body.termsValue(),
                body.contactValue(), body.tagsValue(), body.by().trim()));
    }

    @PutMapping("/{id}")
    public PersonView edit(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody PersonForm body) {
        if (body.version() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "version is required");
        }
        LocalDate gradeFrom = body.gradeFromValue();
        return view(service.edit(sheet.trim(), id, body.version(), body.name().trim(), body.grade(),
                gradeFrom, body.termsValue(), body.termsFromValue(), body.contactValue(), body.tagsValue(), body.by().trim()));
    }

    /**
     * Give a person a grade from the sheet's today, exactly as saving the person form with that grade
     * (and a blank from-date) would: the name, terms, contact and tags are kept.
     */
    @PostMapping("/{id}/grade")
    public PersonView grade(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody InlineGradeForm body) {
        return view(service.grade(sheet.trim(), id, body.version(), body.grade(), body.by().trim()));
    }

    @PostMapping("/{id}/retire")
    public PersonView retire(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody RetireForm body) {
        return view(service.retire(sheet.trim(), id, body.fromValue(), body.by().trim()));
    }

    @PostMapping("/{id}/unretire")
    public PersonView unretire(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody UnretireForm body) {
        return view(service.unretire(sheet.trim(), id, body.by().trim()));
    }

    @PostMapping("/{id}/patrons")
    public PersonView addPatron(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody PatronForm body) {
        return view(service.addPatron(sheet.trim(), id, body.patronId(), body.by().trim()));
    }

    /** Merge the person into another; answers with the person merged into. */
    @PostMapping("/{id}/merge")
    public PersonView merge(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody MergeForm body) {
        return view(merges.merge(sheet.trim(), id, body.intoId(), body.by().trim()));
    }

    /** Transfer the person to another sheet; they leave this one. */
    @PostMapping("/{id}/transfer")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void transfer(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody TransferForm body) {
        transfers.transfer(sheet.trim(), id, body.toSheet(), body.by().trim());
    }

    /** Undo the last merge into the person: the merged person is back on the sheet. */
    @PostMapping("/{id}/merge-undo")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void mergeUndo(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody MergeUndoForm body) {
        merges.undo(sheet.trim(), id, body.by().trim());
    }

    /** Undo the transfer that brought the person to this sheet: they go back to the sheet they came from. */
    @PostMapping("/{id}/transfer-undo")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void transferUndo(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody TransferUndoForm body) {
        transfers.undo(sheet.trim(), id, body.by().trim());
    }

    @PostMapping("/{id}/aliases")
    public PersonView addAlias(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody AliasForm body) {
        return view(service.addAlias(sheet.trim(), id, body.alias() == null ? null : body.alias().trim(),
                body.by().trim()));
    }

    /** Swap the person with the one above or below them in the list. */
    @PostMapping("/{id}/move")
    public PersonView move(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody MoveForm body) {
        return view(service.move(sheet.trim(), id, "up".equals(body.direction()), body.by().trim()));
    }

    @PostMapping("/{id}/hold")
    public PersonView hold(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody HoldForm body) {
        LocalDate from = body.fromValue();
        LocalDate to = body.toValue();
        return view(service.hold(sheet.trim(), id, from, to, body.by().trim()));
    }

    /** Flag a person with a reason until a date: a steward only. */
    @PostMapping("/{id}/flag")
    public PersonView flag(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody FlagForm body) {
        LocalDate until = body.untilValue();
        return view(service.flag(sheet.trim(), id, body.reason(), until, body.by().trim()));
    }

    /** Name the person's approver. */
    @PostMapping("/{id}/approver")
    public PersonView approver(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long id,
            @Valid @RequestBody ApproverForm body) {
        return view(service.setApprover(sheet.trim(), id, body.user(), body.by().trim()));
    }

    private PersonView view(Person p) {
        return PersonView.of(p, service.patronIds(List.of(p)).getOrDefault(p.getId(), List.of()),
                service.today(p.getSheetId()), service.clashing(p),
                service.snapshotLines(List.of(p)).getOrDefault(p.getId(), List.of()));
    }
}
