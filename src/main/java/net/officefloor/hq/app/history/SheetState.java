package net.officefloor.hq.app.history;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Hold;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.rate.Rate;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetSetting;

/**
 * What a sheet's figures are worked out from, as it stood at one moment: its dated settings and policy
 * date, its rates, its people and their claims, and the rates of its ancestors (parent first, up to three
 * levels up; null in a state kept before sheets had parents), which a grade with no rate of its own in
 * force on a date falls back on. Kept as JSON in a {@link SheetSnapshot}.
 */
public record SheetState(String sheetId, LocalDate policyDate, List<SettingState> settings, List<RateState> rates,
        List<PersonState> people, List<ClaimState> claims, List<List<RateState>> ancestorRates) {

    public record SettingState(String key, LocalDate from, BigDecimal value) {
    }

    /** A rate: its newest values, its forward-only stamp (null: applies to every claim) and its older versions, newest first (null in a state kept before rates were forward-only). */
    public record RateState(String grade, BigDecimal pct, LocalDate from, LocalDate to, Long forwardAfter,
            List<RateVersionState> older) {
    }

    public record RateVersionState(BigDecimal pct, LocalDate to, Long forwardAfter) {
    }

    public record GradeState(LocalDate from, String grade) {
    }

    public record HoldState(LocalDate from, LocalDate to) {
    }

    public record PersonState(long id, String name, String grade, List<GradeState> gradesFrom, Integer terms,
            LocalDate retiredFrom, List<HoldState> holds, List<HoldState> pastRetirements, List<TermsState> termsFrom) {
    }

    /** A person's own terms recorded from a date (null terms: none of their own). */
    public record TermsState(LocalDate from, Integer terms) {
    }

    public record ClaimState(long id, long personId, BigDecimal amount, LocalDate date, String note,
            ClaimStatus status, String number, BigDecimal settledDue, boolean stated, BigDecimal statedDue,
            String corrects, LocalDate dueBy, LocalDate deferredUntil, Integer terms, Long addedSeq,
            Boolean waived, Boolean held, Boolean dueBySet) {
    }

    /** The state of the sheet as the entities given hold it. */
    public static SheetState of(Sheet sheet, List<Rate> rates, List<Person> people, List<Claim> claims,
            List<List<Rate>> ancestorRates, java.util.function.Function<Rate, List<RateVersionState>> olderOf) {
        List<SettingState> settings = new ArrayList<>();
        for (SheetSetting s : sheet.getSettings()) {
            settings.add(new SettingState(s.getKey(), s.getFromDate(), s.getValue()));
        }
        List<RateState> rateStates = rateStates(rates, olderOf);
        List<List<RateState>> ancestors = ancestorRates.stream().map(r -> rateStates(r, olderOf)).toList();
        List<PersonState> personStates = new ArrayList<>();
        for (Person p : people) {
            List<GradeState> grades = new ArrayList<>();
            String first = null;
            for (Map.Entry<LocalDate, String> e : p.grades().entrySet()) {
                if (e.getKey() == null) {
                    first = e.getValue();
                } else {
                    grades.add(new GradeState(e.getKey(), e.getValue()));
                }
            }
            List<HoldState> holds = p.getHolds().stream().map(h -> new HoldState(h.getFrom(), h.getTo())).toList();
            List<HoldState> past = p.getPastRetirements().stream()
                    .map(r -> new HoldState(r.getFrom(), r.getTo())).toList();
            personStates.add(new PersonState(p.getId(), p.getName(), first, grades, p.getTerms(), p.getRetiredFrom(),
                    holds, past, p.getTermsFrom().stream().map(t -> new TermsState(t.getFrom(), t.getTerms())).toList()));
        }
        List<ClaimState> claimStates = claims.stream()
                .map(c -> new ClaimState(c.getId(), c.getPersonId(), c.getAmount(), c.getDate(), c.getNote(),
                        c.getStatus(), c.getNumber(), c.getSettledDue(), c.isStated(), c.getStatedDue(),
                        c.getCorrects(), c.getDueBy(), c.getDeferredUntil(), c.getTerms(), c.getAddedSeq(),
                        c.isWaived(), c.isHeld(), c.isDueBySet()))
                .toList();
        return new SheetState(sheet.getId(), sheet.getPolicyDate(), settings, rateStates, personStates, claimStates,
                ancestors);
    }

    private static List<RateState> rateStates(List<Rate> rates,
            java.util.function.Function<Rate, List<RateVersionState>> olderOf) {
        return rates.stream()
                .map(r -> new RateState(r.getGrade(), r.getPct(), r.getFromDate(), r.getToDate(), r.getForwardAfter(),
                        olderOf.apply(r)))
                .toList();
    }

    /**
     * The sheet as it stood, its today the day given, as detached objects that are never saved: the
     * sheet, its people by id and their claims by id.
     */
    public View view(LocalDate today) {
        return new View(this, today);
    }

    /** Detached objects built from a state: worked out from, never saved. */
    public static final class View implements RollupService.Book {

        private final Sheet sheet;
        private final List<RateState> rates;
        private final List<List<RateState>> ancestorRates;
        private final Map<Long, Person> people = new LinkedHashMap<>();
        private final Map<Long, Claim> claims = new LinkedHashMap<>();
        private final Map<Claim, String> numbers = new java.util.IdentityHashMap<>();

        private View(SheetState state, LocalDate today) {
            sheet = new Sheet(state.sheetId(), "", Instant.EPOCH);
            sheet.setToday(today);
            sheet.setPolicyDate(state.policyDate());
            for (SettingState s : state.settings()) {
                sheet.recordSetting(s.key(), s.from(), s.value());
            }
            rates = state.rates();
            ancestorRates = state.ancestorRates() == null ? List.of() : state.ancestorRates();
            for (PersonState ps : state.people()) {
                Person p = new Person(state.sheetId(), ps.name(), ps.grade());
                ps.gradesFrom().forEach(g -> p.setGradeFrom(g.from(), g.grade()));
                p.setTerms(ps.terms());
                if (ps.termsFrom() != null) {
                    ps.termsFrom().forEach(t -> p.setTermsFrom(t.from(), t.terms()));
                }
                p.setRetiredFrom(ps.retiredFrom());
                ps.holds().forEach(h -> p.addHold(new Hold(h.from(), h.to())));
                if (ps.pastRetirements() != null) {
                    ps.pastRetirements().forEach(r -> p.addPastRetirement(
                            new net.officefloor.hq.app.person.PastRetirement(r.from(), r.to())));
                }
                people.put(ps.id(), p);
            }
            for (ClaimState cs : state.claims()) {
                Claim c = new Claim(state.sheetId(), cs.personId(), cs.amount(), cs.date(), cs.note());
                c.setStatus(cs.status());
                c.setSettledDue(cs.settledDue());
                c.bind(cs.stated(), cs.statedDue());
                c.setCorrects(cs.corrects());
                c.setDueBy(cs.dueBy());
                c.setTerms(cs.terms());
                c.setDeferredUntil(cs.deferredUntil());
                c.setWaived(Boolean.TRUE.equals(cs.waived()));
                c.setHeld(Boolean.TRUE.equals(cs.held()));
                c.setDueBySet(Boolean.TRUE.equals(cs.dueBySet()));
                c.setAddedSeq(cs.addedSeq() == null ? 0 : cs.addedSeq());
                claims.put(cs.id(), c);
                numbers.put(c, cs.number());
            }
        }

        /** The person by id, if they were on the sheet. */
        public Optional<Person> person(long id) {
            return Optional.ofNullable(people.get(id));
        }

        /** The person's claims then, by claim id. */
        public Map<Long, Claim> claimsOf(long personId) {
            Map<Long, Claim> theirs = new LinkedHashMap<>();
            claims.forEach((id, c) -> {
                if (c.getPersonId() == personId) {
                    theirs.put(id, c);
                }
            });
            return theirs;
        }

        @Override
        public Sheet sheet() {
            return sheet;
        }

        @Override
        public Optional<Rate> rateInForce(String grade, LocalDate date) {
            Optional<Rate> own = inForce(rates, grade, date);
            for (int i = 0; own.isEmpty() && i < ancestorRates.size(); i++) {
                own = inForce(ancestorRates.get(i), grade, date);
            }
            return own;
        }

        @Override
        public Optional<Rate> rateForClaim(String grade, LocalDate date, long addedSeq) {
            Optional<Rate> own = claimRate(rates, grade, date, addedSeq);
            for (int i = 0; own.isEmpty() && i < ancestorRates.size(); i++) {
                own = claimRate(ancestorRates.get(i), grade, date, addedSeq);
            }
            return own;
        }

        private Optional<Rate> claimRate(List<RateState> rates, String grade, LocalDate date, long addedSeq) {
            return net.officefloor.hq.app.rate.RateChoice.choose(sheet.getId(), grade, date, addedSeq, rates.stream()
                    .filter(r -> r.grade().equals(grade))
                    .map(r -> new net.officefloor.hq.app.rate.RateChoice.Candidate(r.from(),
                            new net.officefloor.hq.app.rate.RateChoice.Values(r.pct(), r.to(), r.forwardAfter()),
                            () -> r.older() == null ? List.<net.officefloor.hq.app.rate.RateChoice.Values>of()
                                    : r.older().stream().map(v -> new net.officefloor.hq.app.rate.RateChoice.Values(
                                            v.pct(), v.to(), v.forwardAfter())).toList()))
                    .toList());
        }

        private Optional<Rate> inForce(List<RateState> rates, String grade, LocalDate date) {
            return rates.stream()
                    .filter(r -> r.grade().equals(grade))
                    .filter(r -> r.from() == null || !r.from().isAfter(date))
                    .max(Comparator.comparing(RateState::from, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .filter(r -> r.to() == null || !r.to().isBefore(date))
                    .map(r -> {
                        Rate rate = new Rate(sheet.getId(), r.grade(), r.from(), r.pct());
                        rate.setToDate(r.to());
                        return rate;
                    });
        }

        @Override
        public LocalDate roundingDate(Claim c) {
            if (c.getCorrects() == null) {
                return c.getDate();
            }
            return claims.values().stream()
                    .filter(o -> o.getPersonId().equals(c.getPersonId()) && c.getCorrects().equals(numbers.get(o)))
                    .map(Claim::getDate)
                    .findFirst().orElse(c.getDate());
        }
    }
}
