package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolController.MemberView;
import net.officefloor.hq.app.pool.PoolController.PoolView;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's pools and their members' cuts, as they stand now or as they stood at the end of a day. */
@Component
public class PoolViews {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    private static final long CREW_ADDED_BASE = PoolController.CREW_ADDED_BASE;

    private final PoolService service;
    private final PersonRepository people;
    private final net.officefloor.hq.app.history.HistoryService history;
    private final net.officefloor.hq.app.crew.CrewService crews;

    public PoolViews(PoolService service, PersonRepository people,
            net.officefloor.hq.app.history.HistoryService history, net.officefloor.hq.app.crew.CrewService crews) {
        this.service = service;
        this.people = people;
        this.history = history;
        this.crews = crews;
    }

    /** Each member's cut on the sheet now ({@code day} null) or at the end of {@code day}, by
     *  {@link #memberKey}; null for a member with no cut. */
    @Transactional(readOnly = true)
    public Map<String, String> cutsByMember(String sheet, java.time.LocalDate day) {
        Map<String, String> cuts = new HashMap<>();
        for (PoolView v : views(sheet, day)) {
            for (MemberView m : v.members()) {
                cuts.put(memberKey(v, m), m.cut());
            }
        }
        return cuts;
    }

    /** Each person's cut total on the sheet now ({@code day} null) or at the end of {@code day}:
     *  their cuts across every pool (and crew) they are a member of, added up, as each shows them
     *  (one that shows no cuts adds nothing); a person with no cut is absent. */
    @Transactional(readOnly = true)
    public Map<Long, java.math.BigDecimal> cutTotals(String sheet, java.time.LocalDate day) {
        Map<Long, java.math.BigDecimal> totals = new HashMap<>();
        for (PoolView v : views(sheet, day)) {
            for (MemberView m : v.members()) {
                if (m.pool() == null && m.personId() != null && m.cut() != null) {
                    totals.merge(m.personId(), new java.math.BigDecimal(m.cut()), java.math.BigDecimal::add);
                }
            }
        }
        return totals;
    }

    /** Who a member is across the sheet's history: its pool (or crew) and the person or pool in it. */
    static String memberKey(PoolView v, MemberView m) {
        return (v.crew() ? "crew:" : "pool:") + v.name() + "/"
                + (m.personId() != null ? "person:" + m.personId() : "pool:" + m.pool());
    }

    /** The sheet's pools as they stand now ({@code day} null), or as they stood at the end of
     *  {@code day}, that day standing in for the sheet's today. */
    public List<PoolView> views(String sheet, java.time.LocalDate day) {
        // With a day, the pools and their members are as they stood then, members are in force by
        // that date, people are as they stood then and the pot is the sheet's pot as it stood then.
        List<Pool> pools = day != null
                ? history.listAsOf(sheet, Pool.class, day).stream()
                        .sorted(java.util.Comparator.comparing(Pool::getName)).toList()
                : service.list(sheet);
        BigDecimal sheetPot = day != null ? history.sheetOrStartAsOf(sheet, day).getPot() : service.pot(sheet);
        java.time.LocalDate today = day != null ? day : service.today(sheet);
        List<Person> listed = day != null ? history.listAsOf(sheet, Person.class, day)
                : people.findBySheetIdOrderByPositionAscIdAsc(sheet);
        Map<Long, Person> byId = listed.stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, Pool> poolById = pools.stream().collect(Collectors.toMap(Pool::getId, Function.identity()));
        Set<Long> poolIds = pools.stream().map(Pool::getId).collect(Collectors.toSet());
        List<PoolMember> allMembers = day != null
                ? history.listAsOf(sheet, PoolMember.class, day).stream()
                        .filter(m -> poolIds.contains(m.getPoolId()))
                        .sorted(java.util.Comparator.comparing(PoolMember::getId)).toList()
                : service.members(pools);
        Map<Long, List<PoolMember>> byPool = allMembers.stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId));
        Set<Long> nested = new HashSet<>();
        byPool.values().forEach(l -> l.forEach(m -> {
            if (m.getMemberPoolId() != null) {
                nested.add(m.getMemberPoolId());
            }
        }));
        Map<Long, PoolView> views = new HashMap<>();
        // Top-down from each pool that is a member of none, so each nested pool gets its pot first.
        for (Pool p : pools) {
            if (!nested.contains(p.getId())) {
                view(p, sheetPot, byPool, byId, poolById, views, 0, today);
            }
        }
        List<PoolView> out = new ArrayList<>();
        for (Pool p : pools) {
            // A pool left out (only by a cycle the service never allows) shows with no pot.
            out.add(views.computeIfAbsent(p.getId(), id -> view(p, null, byPool, byId, poolById, new HashMap<>(), PoolService.MAX_DEPTH * 4, today)));
        }
        // Each crew as a pool of the sheet's pot: its lead and members at equal shares.
        List<net.officefloor.hq.app.crew.Crew> crewList = day != null
                ? history.listAsOf(sheet, net.officefloor.hq.app.crew.Crew.class, day).stream()
                        .sorted(java.util.Comparator.comparing(net.officefloor.hq.app.crew.Crew::getName)).toList()
                : crews.list(sheet);
        Set<Long> crewIds = crewList.stream().map(net.officefloor.hq.app.crew.Crew::getId).collect(Collectors.toSet());
        List<net.officefloor.hq.app.crew.CrewMember> allCrewMembers = day != null
                ? history.listAsOf(sheet, net.officefloor.hq.app.crew.CrewMember.class, day).stream()
                        .filter(m -> crewIds.contains(m.getCrewId()))
                        .sorted(java.util.Comparator.comparing(net.officefloor.hq.app.crew.CrewMember::getId)).toList()
                : crews.members(crewList);
        Map<Long, List<net.officefloor.hq.app.crew.CrewMember>> crewMembers = allCrewMembers.stream()
                .collect(Collectors.groupingBy(net.officefloor.hq.app.crew.CrewMember::getCrewId));
        for (net.officefloor.hq.app.crew.Crew c : crewList) {
            List<Long> in = new ArrayList<>();
            in.add(c.getLeadPersonId());
            crewMembers.getOrDefault(c.getId(), List.of()).forEach(m -> in.add(m.getPersonId()));
            // With an as-of date set, a person not yet on the sheet then is not in the crew.
            in.removeIf(id -> id == null || !byId.containsKey(id));
            List<PoolMember> of = new ArrayList<>();
            if (!in.isEmpty()) {
                BigDecimal each = HUNDRED.divide(BigDecimal.valueOf(in.size()), 2, RoundingMode.HALF_EVEN);
                BigDecimal remainder = HUNDRED.subtract(each.multiply(BigDecimal.valueOf(in.size())));
                for (int i = 0; i < in.size(); i++) {
                    of.add(new PoolMember(null, in.get(i), i == 0 ? each.add(remainder) : each));
                }
            }
            out.add(view(c.getName(), CREW_ADDED_BASE + c.getId(), true, of, sheetPot, byPool, byId, poolById,
                    new HashMap<>(), 0, today, null));
        }
        out.sort(java.util.Comparator.comparing(PoolView::name));
        return out;
    }

    private PoolView view(Pool p, BigDecimal pot, Map<Long, List<PoolMember>> byPool, Map<Long, Person> byId,
            Map<Long, Pool> poolById, Map<Long, PoolView> views, int depth, java.time.LocalDate today) {
        return view(p.getName(), p.getId(), false, byPool.getOrDefault(p.getId(), List.of()), pot, byPool, byId,
                poolById, views, depth, today, p.getId());
    }

    /** A pool's view from its members; {@code key} is where it is kept in {@code views} (null: not kept). */
    private PoolView view(String name, long added, boolean crew, List<PoolMember> of, BigDecimal pot,
            Map<Long, List<PoolMember>> byPool, Map<Long, Person> byId, Map<Long, Pool> poolById,
            Map<Long, PoolView> views, int depth, java.time.LocalDate today, Long key) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        // A member whose dates do not include the sheet's today is left out entirely: not in the
        // total share, not in the balance, no cut.
        List<Boolean> inForce = new ArrayList<>();
        List<Boolean> retiredFlags = new ArrayList<>();
        // A retired member, or one with a hold in force on the sheet's today, gets no cut.
        List<Boolean> noCut = new ArrayList<>();
        boolean anyInForce = false;
        boolean allRetired = true;
        for (PoolMember m : of) {
            Person person = m.getPersonId() == null ? null : byId.get(m.getPersonId());
            boolean retired = person != null && person.isRetired();
            boolean dated = m.inForceOn(today);
            inForce.add(dated);
            retiredFlags.add(retired);
            noCut.add(!dated || retired || (person != null && person.heldOn(today)));
            if (dated) {
                total = total.add(m.getShare());
                anyInForce = true;
                allRetired &= retired;
            }
        }
        boolean balanced = total.compareTo(HUNDRED) == 0;
        // A pool whose every member (in force) is retired shows no cuts.
        List<BigDecimal> cuts = balanced && pot != null && !(anyInForce && allRetired)
                ? PoolService.cuts(pot, of.stream().map(PoolMember::getShare).toList(), noCut)
                : null;
        List<MemberView> members = new ArrayList<>();
        for (int i = 0; i < of.size(); i++) {
            PoolMember m = of.get(i);
            String share = m.getShare().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
            String cut = cuts == null || !inForce.get(i) ? null : cuts.get(i).toPlainString();
            if (m.getMemberPoolId() != null) {
                Pool sub = poolById.get(m.getMemberPoolId());
                String subName = sub == null ? "" : sub.getName();
                members.add(new MemberView(null, subName, subName, share, false, cut, str(m.getFromDate()), str(m.getToDate())));
                if (sub != null && depth < PoolService.MAX_DEPTH * 4 && !views.containsKey(sub.getId())) {
                    view(sub, cuts == null || !inForce.get(i) ? null : cuts.get(i), byPool, byId, poolById, views, depth + 1, today);
                }
            } else {
                Person person = byId.get(m.getPersonId());
                members.add(new MemberView(m.getPersonId(), null, person == null ? "" : person.getName(), share,
                        retiredFlags.get(i), cut, str(m.getFromDate()), str(m.getToDate())));
            }
        }
        PoolView view = new PoolView(name, total.setScale(2).toPlainString(), balanced, members, added, crew);
        if (key != null) {
            views.put(key, view);
        }
        return view;
    }

    private static String str(java.time.LocalDate d) {
        return d == null ? null : d.toString();
    }

}
