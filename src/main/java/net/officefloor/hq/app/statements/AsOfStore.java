package net.officefloor.hq.app.statements;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimFigures;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.people.Grade;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.rates.Rate;
import net.officefloor.hq.app.settings.Setting;
import net.officefloor.hq.app.sheet.TodayChanging;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet as it stood at the end of a past day, for a statement taken as of that date. As the sheet's today moves off
 * a day, everything a claim's figure is worked out from (the claims, the people with their grades, holds, retirements
 * and terms, the rates, the dated settings and the policy date) is recorded as it stands then: it holds every change
 * made while the today was on or before that day, and none made later.
 */
@Component
public class AsOfStore {

    /** A claim as it stood then, with its id. */
    public record Held(long id, Claim claim) {}

    /** The sheet as it stood at the end of {@code book.today()}: its people by id and their claims, oldest first. */
    public record State(ClaimFigures.Book book, Map<Long, Person> people, List<Held> claims) {}

    private final JdbcTemplate jdbc;

    public AsOfStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Record the sheet as it stands at the end of the day the today is moving off. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onTodayChanging(TodayChanging changing) {
        String sheetId = changing.sheetId();
        String policy = jdbc.query("select setting_value from sheet_setting where sheet_id = ? and setting_key = ?",
                rs -> rs.next() ? rs.getString(1) : null, sheetId, Setting.POLICY_DATE);
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "insert into asof_mark (sheet_id, end_of, policy_date) values (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, sheetId);
            ps.setDate(2, Date.valueOf(changing.from()));
            ps.setString(3, policy);
            return ps;
        }, key);
        long mark = ((Number) key.getKeyList().get(0).values().iterator().next()).longValue();
        jdbc.update("insert into asof_claim (mark_id, claim_id, person_id, amount, claim_date, status, settled_due, stated,"
                + " stated_due, corrects, number_label, due_by, deferred_until, added_seq, waived, held) select ?, id, person_id, amount, claim_date,"
                + " status, settled_due, stated, stated_due, corrects, number_label, due_by, deferred_until, added_seq, waived, held from claim"
                + " where sheet_id = ?", mark, sheetId);
        jdbc.update("insert into asof_person (mark_id, person_id, name, retired_from, terms)"
                + " select ?, id, name, retired_from, terms from person where sheet_id = ?", mark, sheetId);
        jdbc.update("insert into asof_person_grade (mark_id, person_id, from_date, grade) select ?, g.person_id,"
                + " g.from_date, g.grade from person_grade g join person p on p.id = g.person_id where p.sheet_id = ?",
                mark, sheetId);
        jdbc.update("insert into asof_person_terms (mark_id, person_id, from_date, terms) select ?, t.person_id,"
                + " t.from_date, t.terms from person_terms t join person p on p.id = t.person_id where p.sheet_id = ?",
                mark, sheetId);
        jdbc.update("insert into asof_person_hold (mark_id, person_id, from_date, to_date) select ?, h.person_id,"
                + " h.from_date, h.to_date from person_hold h join person p on p.id = h.person_id where p.sheet_id = ?",
                mark, sheetId);
        jdbc.update("insert into asof_rate (mark_id, grade, from_date, to_date, rate, forward_seq)"
                + " select ?, grade, from_date, to_date, rate, forward_seq from rate where sheet_id = ?", mark, sheetId);
        jdbc.update("insert into asof_setting (mark_id, setting_key, from_date, setting_value)"
                + " select ?, setting_key, from_date, setting_value from sheet_setting_dated where sheet_id = ?",
                mark, sheetId);
    }

    /** The sheet as it stood at the end of {@code asOf}, a date before its today: the latest record made at or before
     *  that day; before any, an empty sheet. */
    @Transactional(propagation = Propagation.MANDATORY)
    public State at(String sheetId, LocalDate asOf) {
        List<Long> marks = jdbc.query("select id from asof_mark where sheet_id = ? and end_of <= ? order by id desc",
                (rs, n) -> rs.getLong(1), sheetId, Date.valueOf(asOf));
        Long mark = marks.isEmpty() ? null : marks.get(0);
        String policy = mark == null ? null : jdbc.queryForObject(
                "select policy_date from asof_mark where id = ?", String.class, mark);

        // the people, with their grades and holds
        Map<Long, Person> people = new LinkedHashMap<>();
        Map<Long, List<Object[]>> grades = new HashMap<>();
        if (mark != null) {
            jdbc.query("select person_id, from_date, grade from asof_person_grade where mark_id = ?", rs -> {
                grades.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                        .add(new Object[]{toDate(rs.getDate(2)), Grade.valueOf(rs.getString(3))});
            }, mark);
            jdbc.query("select person_id, name, retired_from, terms from asof_person where mark_id = ? order by person_id",
                    rs -> {
                        long id = rs.getLong(1);
                        List<Object[]> gs = new ArrayList<>(grades.getOrDefault(id, List.of()));
                        gs.sort(Comparator.comparing(g -> (LocalDate) g[0], Comparator.nullsFirst(Comparator.naturalOrder())));
                        Grade first = gs.isEmpty() ? Grade.A : (Grade) gs.get(0)[1];
                        Person p = new Person(sheetId, rs.getString(2), first);
                        for (int i = 1; i < gs.size(); i++) p.gradeFrom((LocalDate) gs.get(i)[0], (Grade) gs.get(i)[1]);
                        p.setRetiredFrom(toDate(rs.getDate(3)));
                        int terms = rs.getInt(4);
                        p.setTerms(rs.wasNull() ? null : terms);
                        people.put(id, p);
                    }, mark);
            jdbc.query("select person_id, from_date, terms from asof_person_terms where mark_id = ?", rs -> {
                Person p = people.get(rs.getLong(1));
                int terms = rs.getInt(3);
                if (p != null) p.termsFrom(toDate(rs.getDate(2)), rs.wasNull() ? null : terms);
            }, mark);
            jdbc.query("select person_id, from_date, to_date from asof_person_hold where mark_id = ?", rs -> {
                Person p = people.get(rs.getLong(1));
                if (p != null) p.hold(toDate(rs.getDate(2)), toDate(rs.getDate(3)));
            }, mark);
        }

        // the claims, oldest first, and the date of each numbered one
        List<Held> claims = new ArrayList<>();
        Map<String, LocalDate> numbered = new HashMap<>();
        if (mark != null) {
            jdbc.query("select claim_id, person_id, amount, claim_date, status, settled_due, stated, stated_due, corrects,"
                    + " number_label, due_by, deferred_until, added_seq, waived, held from asof_claim where mark_id = ? order by claim_id", rs -> {
                Claim c = new Claim(sheetId, rs.getLong(2), rs.getBigDecimal(3), toDate(rs.getDate(4)), "",
                        toDate(rs.getDate(11)));
                c.setStatus(ClaimStatus.valueOf(rs.getString(5)));
                c.setSettledDue(rs.getBigDecimal(6));
                c.bind(rs.getBoolean(7), rs.getBigDecimal(8));
                c.setCorrects(rs.getString(9));
                c.setDeferredUntil(toDate(rs.getDate(12)));
                c.setAddedSeq(rs.getLong(13));
                c.setWaived(rs.getBoolean(14));
                c.setHeld(rs.getBoolean(15));
                String number = rs.getString(10);
                if (number != null) numbered.put(number, c.getDate());
                claims.add(new Held(rs.getLong(1), c));
            }, mark);
        }

        // the rates and the dated settings
        List<Rate> rates = new ArrayList<>();
        List<Object[]> dated = new ArrayList<>();
        if (mark != null) {
            jdbc.query("select grade, from_date, to_date, rate, forward_seq from asof_rate where mark_id = ?", rs -> {
                Rate r = new Rate(sheetId, Grade.valueOf(rs.getString(1)), toDate(rs.getDate(2)), rs.getBigDecimal(4));
                long forward = rs.getLong(5);
                r.setForwardSeq(rs.wasNull() ? null : forward);
                r.setTo(toDate(rs.getDate(3)));
                rates.add(r);
            }, mark);
            jdbc.query("select setting_key, from_date, setting_value from asof_setting where mark_id = ?", rs -> {
                dated.add(new Object[]{rs.getString(1), toDate(rs.getDate(2)), rs.getString(3)});
            }, mark);
        }

        LocalDate policyDate = policy == null || policy.isBlank() ? asOf : LocalDate.parse(policy);
        ClaimFigures.Book book = new ClaimFigures.Book() {
            public LocalDate today() { return asOf; }
            public LocalDate policyDate() { return policyDate; }
            public Optional<LocalDate> dateOfClaimNumbered(String number) {
                return Optional.ofNullable(numbered.get(number));
            }
            public Optional<String> dated(String key, LocalDate on) {
                return dated.stream()
                        .filter(d -> key.equals(d[0]) && !((LocalDate) d[1]).isAfter(on))
                        .max(Comparator.comparing(d -> (LocalDate) d[1]))
                        .map(d -> (String) d[2])
                        .filter(v -> !v.isBlank());
            }
            public Optional<Rate> rateInForce(Grade grade, LocalDate on, long addedSeq) {
                return rates.stream()
                        .filter(r -> r.getGrade() == grade && r.appliesOn(on) && r.appliesTo(addedSeq))
                        .max(Comparator.comparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                        .filter(r -> !r.endedBy(on));
            }
        };
        return new State(book, people, claims);
    }

    private static LocalDate toDate(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
