package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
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

@RestController
@RequestMapping("/api/sheets/{sheetId}/pools")
public class PoolController {

    public record PoolRequest(@NotBlank @Size(max = 200) String user, @NotNull @Size(max = 200) String name) {
    }

    public record MemberRequest(@NotBlank @Size(max = 200) String user, @NotNull Long personId,
            @NotNull @Digits(integer = 3, fraction = 2) BigDecimal share) {
    }

    /** A member as the screen sees it: {@code share} has two decimals; {@code retired} is whether
     *  the person has a retirement date set (their share then counts as 0.00 toward the total);
     *  {@code cut} their cut of the sheet's pot with two decimals, or null when the pool is not
     *  balanced or the sheet has no pot. */
    public record MemberView(long personId, String name, String share, boolean retired, String cut) {
    }

    /** A pool as the screen sees it: {@code totalShare} is its members' shares, a retired member's
     *  counting 0.00; {@code balanced} is whether that total is exactly 100.00. */
    public record PoolView(String name, String totalShare, boolean balanced, List<MemberView> members) {
    }

    /** What was added: its id. */
    public record Added(long id) {
    }

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final PoolService service;
    private final PersonRepository people;

    public PoolController(PoolService service, PersonRepository people) {
        this.service = service;
        this.people = people;
    }

    /** The sheet's pools, by name, each with its members in the order they were added. */
    @GetMapping
    @Transactional(readOnly = true)
    public List<PoolView> list(@PathVariable String sheetId) {
        String sheet = sheetId.trim();
        List<Pool> pools = service.list(sheet);
        BigDecimal pot = service.pot(sheet);
        Map<Long, Person> byId = people.findBySheetIdOrderByIdAsc(sheet).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = service.members(pools).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId));
        List<PoolView> out = new ArrayList<>();
        for (Pool p : pools) {
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            List<PoolMember> of = byPool.getOrDefault(p.getId(), List.of());
            List<Boolean> retiredFlags = new ArrayList<>();
            for (PoolMember m : of) {
                Person person = byId.get(m.getPersonId());
                boolean retired = person != null && person.isRetired();
                retiredFlags.add(retired);
                if (!retired) {
                    total = total.add(m.getShare());
                }
            }
            boolean balanced = total.compareTo(HUNDRED) == 0;
            List<BigDecimal> cuts = balanced && pot != null
                    ? PoolService.cuts(pot, of.stream().map(PoolMember::getShare).toList(), retiredFlags)
                    : null;
            List<MemberView> views = new ArrayList<>();
            for (int i = 0; i < of.size(); i++) {
                PoolMember m = of.get(i);
                Person person = byId.get(m.getPersonId());
                views.add(new MemberView(m.getPersonId(), person == null ? "" : person.getName(),
                        m.getShare().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), retiredFlags.get(i),
                        cuts == null ? null : cuts.get(i).toPlainString()));
            }
            out.add(new PoolView(p.getName(), total.setScale(2).toPlainString(), balanced, views));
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
        return new Added(service.addMember(sheetId.trim(), request.user().trim(), pool, request.personId(), request.share()).getId());
    }

    /** A concurrent add of the same pool, or the same member, hit a unique index: refused. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void duplicate() {
    }
}
