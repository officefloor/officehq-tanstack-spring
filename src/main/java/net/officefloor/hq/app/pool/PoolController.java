package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/sheets/{sheetId}/pools")
public class PoolController {

    public record PoolRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 200) String name) {
    }

    /** A member to add: a person ({@code personId}) or another pool of the sheet ({@code pool}, its
     *  name), exactly one of the two, with a share. */
    public record MemberRequest(@NotBlank @Size(max = 200) String user, Long personId, @Size(max = 200) String pool,
            @NotNull @Digits(integer = 3, fraction = 2) BigDecimal share, java.time.LocalDate from,
            java.time.LocalDate to) {
    }

    /** A member as the screen sees it: a person ({@code personId}, with {@code pool} null) or another
     *  pool ({@code pool} its name, with {@code personId} null); {@code name} is the person's or the
     *  pool's name; {@code share} has two decimals; {@code retired} is whether the person has a
     *  retirement date set (their share still counts toward the total, but they get no cut: it is
     *  spread over the other members; a pool never is);
     *  {@code cut} their cut of the pool's pot with two decimals, or null when the pool is not
     *  balanced or has no pot, or when the member's dates do not include the sheet's today;
     *  {@code from} and {@code to} are the membership's dates (yyyy-mm-dd), or null when not given;
     *  {@code periodCuts} has, for every period whose to-date is on or before the sheet's today (in
     *  the periods' order), the member's cut as it stood at the end of that period (the pool, its
     *  members, the pot and the holds as they were then, that day as the sheet's today), null when
     *  there was none. */
    public record MemberView(Long personId, String pool, String name, String share, boolean retired, String cut,
            String from, String to, List<PeriodCut> periodCuts) {

        MemberView(Long personId, String pool, String name, String share, boolean retired, String cut, String from,
                String to) {
            this(personId, pool, name, share, retired, cut, from, to, List.of());
        }

        MemberView withPeriodCuts(List<PeriodCut> cuts) {
            return new MemberView(personId, pool, name, share, retired, cut, from, to, cuts);
        }
    }

    /** A member's cut at the end of a period ({@code period} its name): two decimals, or null for none. */
    public record PeriodCut(String period, String cut) {
    }

    /** A pool as the screen sees it: {@code totalShare} is its members' shares, a retired member's
     *  counting as given and a member whose dates do not include the sheet's today not counting; {@code balanced} is whether that total is exactly 100.00; {@code added} orders pools by when they were added (ascending). */
    public record PoolView(String name, String totalShare, boolean balanced, List<MemberView> members, long added,
            boolean crew) {
    }

    /** Crews come after the pools in the order added: a crew's {@code added} is this plus its id. */
    static final long CREW_ADDED_BASE = 1_000_000_000_000L;

    /** What was added: its id. */
    public record Added(long id) {
    }

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final PoolService service;
    private final PersonRepository people;
    private final net.officefloor.hq.app.history.AsOf asOf;
    private final net.officefloor.hq.app.history.HistoryService history;

    private final net.officefloor.hq.app.crew.CrewService crews;
    private final net.officefloor.hq.app.period.PeriodRepository periods;

    public PoolController(PoolService service, PersonRepository people, net.officefloor.hq.app.history.AsOf asOf,
            net.officefloor.hq.app.history.HistoryService history, net.officefloor.hq.app.crew.CrewService crews,
            net.officefloor.hq.app.period.PeriodRepository periods) {
        this.crews = crews;
        this.periods = periods;
        this.service = service;
        this.people = people;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's pools, by name, each with its members in the order they were added; every crew is
     *  a pool too, under its name, with its lead and then its members (in the order added) at equal
     *  shares of 100.00 (as patrons' shares are split, the remainder on the lead). A pool that
     *  is a member of none has the sheet's pot; a pool that is a member of another has its cut in
     *  that pool as its pot (none when that pool has no cuts). */
    @GetMapping
    @Transactional(readOnly = true)
    public List<PoolView> list(@PathVariable String sheetId) {
        String sheet = sheetId.trim();
        java.time.LocalDate day = asOf.date().orElse(null);
        List<PoolView> now = views(sheet, day);
        java.time.LocalDate today = day != null ? day : service.today(sheet);
        // Each period ended by the sheet's today: the pools as they stood at the end of it.
        List<net.officefloor.hq.app.period.Period> ended = (day != null
                ? history.listAsOf(sheet, net.officefloor.hq.app.period.Period.class, day)
                : periods.findBySheetIdOrderByFromDateAsc(sheet)).stream()
                .filter(p -> today != null && !p.getToDate().isAfter(today))
                .sorted(java.util.Comparator.comparing(net.officefloor.hq.app.period.Period::getFromDate)
                        .thenComparing(net.officefloor.hq.app.period.Period::getName))
                .toList();
        if (ended.isEmpty()) {
            return now;
        }
        Map<java.time.LocalDate, Map<String, String>> byEnd = new HashMap<>();
        for (net.officefloor.hq.app.period.Period p : ended) {
            byEnd.computeIfAbsent(p.getToDate(), end -> {
                Map<String, String> cuts = new HashMap<>();
                for (PoolView v : views(sheet, end)) {
                    for (MemberView m : v.members()) {
                        cuts.put(memberKey(v, m), m.cut());
                    }
                }
                return cuts;
            });
        }
        List<PoolView> out = new ArrayList<>();
        for (PoolView v : now) {
            List<MemberView> members = new ArrayList<>();
            for (MemberView m : v.members()) {
                List<PeriodCut> cuts = new ArrayList<>();
                for (net.officefloor.hq.app.period.Period p : ended) {
                    cuts.add(new PeriodCut(p.getName(), byEnd.get(p.getToDate()).get(memberKey(v, m))));
                }
                members.add(m.withPeriodCuts(cuts));
            }
            out.add(new PoolView(v.name(), v.totalShare(), v.balanced(), members, v.added(), v.crew()));
        }
        return out;
    }

    /** Who a member is across the sheet's history: its pool (or crew) and the person or pool in it. */
    private static String memberKey(PoolView v, MemberView m) {
        return (v.crew() ? "crew:" : "pool:") + v.name() + "/"
                + (m.personId() != null ? "person:" + m.personId() : "pool:" + m.pool());
    }

    /** The sheet's pools as they stand now ({@code day} null), or as they stood at the end of
     *  {@code day}, that day standing in for the sheet's today. */
    private List<PoolView> views(String sheet, java.time.LocalDate day) {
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

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Added add(@PathVariable String sheetId, @Valid @RequestBody PoolRequest request) {
        return new Added(service.add(sheetId.trim(), request.user().trim(), request.name()).getId());
    }

    @PostMapping("/{pool}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public Added addMember(@PathVariable String sheetId, @PathVariable String pool,
            @Valid @RequestBody MemberRequest request) {
        boolean byPerson = request.personId() != null;
        boolean byPool = request.pool() != null && !request.pool().isBlank();
        if (byPerson == byPool) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a person or a pool");
        }
        if (byPool) {
            return new Added(service.addPoolMember(sheetId.trim(), request.user().trim(), pool, request.pool(),
                    request.share(), request.from(), request.to()).getId());
        }
        return new Added(service.addMember(sheetId.trim(), request.user().trim(), pool, request.personId(), request.share(),
                request.from(), request.to()).getId());
    }

    /** A concurrent add of the same pool, or the same member, hit a unique index: refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
