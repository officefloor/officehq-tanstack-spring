package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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


    private final PoolService service;
    private final PoolViews poolViews;
    private final net.officefloor.hq.app.history.AsOf asOf;
    private final net.officefloor.hq.app.history.HistoryService history;
    private final net.officefloor.hq.app.period.PeriodRepository periods;

    public PoolController(PoolService service, PoolViews poolViews, net.officefloor.hq.app.history.AsOf asOf,
            net.officefloor.hq.app.history.HistoryService history,
            net.officefloor.hq.app.period.PeriodRepository periods) {
        this.poolViews = poolViews;
        this.periods = periods;
        this.service = service;
        this.asOf = asOf;
        this.history = history;
    }

    /** The sheet's pools, by name, each with its members in the order they were added; every crew is
     *  a pool too, under its name, with its lead and then its members (in the order added) at equal
     *  shares of 100.00 (as patrons' shares are split, the remainder on the lead). A pool that
     *  is a member of none has the sheet's pot; a pool that is a member of another has its cut in
     *  that pool as its pot (none when that pool has no cuts). Each member's period cuts are for the
     *  periods ended by the sheet's today and those closed or soft-closed: a closed or soft-closed
     *  period shows each member's cut fixed at the moment it was closed (none for a member then
     *  without one); any other shows the cut as it stood at the end of the period. */
    @GetMapping
    @Transactional(readOnly = true)
    public List<PoolView> list(@PathVariable String sheetId) {
        String sheet = sheetId.trim();
        java.time.LocalDate day = asOf.date().orElse(null);
        List<PoolView> now = poolViews.views(sheet, day);
        java.time.LocalDate today = day != null ? day : service.today(sheet);
        List<net.officefloor.hq.app.period.Period> shown = (day != null
                ? history.listAsOf(sheet, net.officefloor.hq.app.period.Period.class, day)
                : periods.findBySheetIdOrderByFromDateAsc(sheet)).stream()
                .filter(p -> p.getClosedTotal() != null || (today != null && !p.getToDate().isAfter(today)))
                .sorted(java.util.Comparator.comparing(net.officefloor.hq.app.period.Period::getFromDate)
                        .thenComparing(net.officefloor.hq.app.period.Period::getName))
                .toList();
        if (shown.isEmpty()) {
            return now;
        }
        Map<java.time.LocalDate, Map<String, String>> byEnd = new HashMap<>();
        Map<String, Map<String, String>> byPeriod = new HashMap<>();
        for (net.officefloor.hq.app.period.Period p : shown) {
            if (p.getClosedTotal() != null) {
                Map<String, String> fixed = new HashMap<>();
                p.getPoolCuts().forEach((k, v) -> fixed.put(k, v == null ? null : v.setScale(2).toPlainString()));
                byPeriod.put(p.getName(), fixed);
            } else {
                byPeriod.put(p.getName(), byEnd.computeIfAbsent(p.getToDate(), end -> poolViews.cutsByMember(sheet, end)));
            }
        }
        List<PoolView> out = new ArrayList<>();
        for (PoolView v : now) {
            List<MemberView> members = new ArrayList<>();
            for (MemberView m : v.members()) {
                List<PeriodCut> cuts = new ArrayList<>();
                for (net.officefloor.hq.app.period.Period p : shown) {
                    cuts.add(new PeriodCut(p.getName(), byPeriod.get(p.getName()).get(PoolViews.memberKey(v, m))));
                }
                members.add(m.withPeriodCuts(cuts));
            }
            out.add(new PoolView(v.name(), v.totalShare(), v.balanced(), members, v.added(), v.crew()));
        }
        return out;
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
