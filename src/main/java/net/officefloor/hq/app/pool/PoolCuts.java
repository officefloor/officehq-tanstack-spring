package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolService.MemberLine;
import net.officefloor.hq.app.pool.PoolService.PoolLine;
import net.officefloor.hq.app.sheet.Sheet;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's pools (crews included) with each member's cut of the pot, from the store as it is
 *  now: needs only the repositories, so the rollup can count each person's cut total. */
@Component
public class PoolCuts {

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;

    public PoolCuts(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
                    CrewRepository crews, CrewMemberRepository crewMembers) {
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.crews = crews;
        this.crewMembers = crewMembers;
    }

    /** Each person's cut total by id: their cuts across every pool they are a member of, added up
     *  (a pool that shows no cut, being unbalanced or without a pot, adds nothing). A person with no
     *  cut is not in the map. */
    @Transactional
    public Map<Long, BigDecimal> cutTotals(Sheet sheet) {
        Map<Long, BigDecimal> out = new HashMap<>();
        for (PoolLine line : lines(sheet)) {
            for (MemberLine m : line.members()) {
                if (m.person() != null && m.cut() != null) {
                    out.merge(m.person().getId(), m.cut(), BigDecimal::add);
                }
            }
        }
        return out;
    }

    /** The sheet's pools, stored pools first then the crews, with their members and cuts. */
    @Transactional
    public List<PoolLine> lines(Sheet sheet) {
        String sheetId = sheet.getId();
        BigDecimal sheetPot = sheet.getPot();
        LocalDate today = sheet.getToday();
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        List<Pool> all = new ArrayList<>(pools.findBySheetIdOrderByIdAsc(sheetId));
        Map<Long, List<PoolMember>> byPool = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId, HashMap::new, Collectors.toList()));
        addCrewPools(sheetId, byId, all, byPool);
        Map<Long, Pool> poolsById = all.stream().collect(Collectors.toMap(Pool::getId, Function.identity()));
        Map<Long, PoolLine> lines = new LinkedHashMap<>();
        Map<Long, Long> parentOf = new HashMap<>();
        for (Pool p : all) {
            List<MemberLine> ls = byPool.getOrDefault(p.getId(), List.of()).stream()
                    .filter(m -> m.getPersonId() != null ? byId.containsKey(m.getPersonId())
                            : poolsById.containsKey(m.getMemberPoolId()))
                    .map(m -> new MemberLine(m, m.getPersonId() == null ? null : byId.get(m.getPersonId()),
                            m.getMemberPoolId() == null ? null : poolsById.get(m.getMemberPoolId()),
                            m.isActiveOn(today)))
                    .toList();
            ls.stream().filter(m -> m.pool() != null).forEach(m -> parentOf.put(m.pool().getId(), p.getId()));
            BigDecimal total = ls.stream().map(MemberLine::counted)
                    .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
            lines.put(p.getId(), new PoolLine(p, ls, total));
        }
        // A pool that is a member of none has the sheet's pot; a member pool's pot is its cut in the
        // pool above. Pots flow down from the top pools.
        Map<Long, PoolLine> out = new LinkedHashMap<>(lines);
        for (Pool p : all) {
            if (!parentOf.containsKey(p.getId())) {
                PoolService.spread(p.getId(), sheetPot, today, lines, out, new HashSet<>());
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Each crew (whose lead is on the sheet, or which has no lead) is also a pool, after the stored
     *  pools in the order the crews were added: named as the crew, with the lead (if any) and then the
     *  members (in the order added) as its members at equal shares, 100.00 split as patrons' shares
     *  are (each rounded half to even to two decimals, the remainder on the first). */
    private void addCrewPools(String sheetId, Map<Long, Person> byId, List<Pool> all,
                              Map<Long, List<PoolMember>> byPool) {
        Map<Long, List<CrewMember>> byCrew = crewMembers.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        for (Crew c : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            Long lead = c.getLeadPersonId();
            if (lead != null && !byId.containsKey(lead)) {
                continue;
            }
            List<Long> ids = new ArrayList<>();
            if (lead != null) {
                ids.add(lead);
            }
            byCrew.getOrDefault(c.getId(), List.of()).stream().map(CrewMember::getPersonId)
                    .filter(id -> byId.containsKey(id) && !ids.contains(id)).forEach(ids::add);
            Pool pool = Pool.ofCrew(sheetId, c.getId(), c.getName());
            List<BigDecimal> shares = PoolService.equalShares(ids.size());
            List<PoolMember> ms = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) {
                ms.add(PoolMember.ofCrew(sheetId, pool.getId(), ids.get(i), shares.get(i)));
            }
            all.add(pool);
            byPool.put(pool.getId(), ms);
        }
    }
}
