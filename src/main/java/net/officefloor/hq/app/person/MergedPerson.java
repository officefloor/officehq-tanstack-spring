package net.officefloor.hq.app.person;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * A merged person as they were just before the merge, kept so the merge can be undone: their own
 * values, the claims that came from them (by id, with their place in the claims' list), and the
 * names the person merged into was given (the merged name, then the merged aliases).
 */
public record MergedPerson(
        String name,
        List<Dated> grades,
        Integer terms,
        List<Dated> datedTerms,
        List<String> aliases,
        String contact,
        String tags,
        String originSheetId,
        LocalDate arrivedOn,
        String flagReason,
        LocalDate flagUntil,
        String approver,
        List<Span> holds,
        List<Span> pastRetirements,
        Map<Long, Long> claimOrders,
        List<String> givenNames) {

    /** A value from a date (null: the beginning of time). */
    public record Dated(LocalDate from, String value) {
    }

    /** A from-date to a to-date. */
    public record Span(LocalDate from, LocalDate to) {
    }
}
