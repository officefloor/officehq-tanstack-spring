package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.http.HttpStatus;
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

    public record PoolRequest(@NotNull @Size(max = 200) String name, @NotBlank @Size(max = 200) String user) {
    }

    /**
     * A member as the pool's row sends it: a person of the sheet (personId) or another pool of the sheet
     * (memberPool, its name), and a share percent (two decimals at most).
     */
    public record MemberRequest(Long personId, @Size(max = 200) String memberPool,
            @NotNull @Pattern(regexp = "\\s*\\d{1,3}(\\.\\d{1,2})?\\s*") String share,
            LocalDate from, LocalDate to,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal shareValue() {
            return new BigDecimal(share.strip());
        }
    }

    /**
     * A member as the screen shows it: a person (personId) or a pool (memberPool, its name); the share always
     * carries two decimals; the cut of its pool's pot (two decimals) is null when none.
     */
    public record MemberView(long id, Long personId, String memberPool, String name, String share, boolean retired,
            String cut, LocalDate from, LocalDate to) {
        static MemberView of(PoolMember m, Map<Long, BigDecimal> cuts) {
            BigDecimal cut = cuts.get(m.getId());
            return new MemberView(m.getId(), m.getPerson() == null ? null : m.getPerson().getId(),
                    m.getMemberPool() == null ? null : m.getMemberPool().getName(), m.getName(),
                    m.getShare().setScale(2).toPlainString(), m.isRetired(),
                    cut == null ? null : cut.setScale(2).toPlainString(), m.getFrom(), m.getTo());
        }
    }

    /**
     * A pool as the screen shows it: its members with their cuts of its pot (the sheet's pot, or its cut in the
     * pool it is a member of), total share (a retired member's as given) and whether balanced.
     */
    public record PoolView(long id, String name, List<MemberView> members, String totalShare, boolean balanced) {
        static PoolView of(Pool p, Map<Long, BigDecimal> cuts, LocalDate today) {
            return new PoolView(p.getId(), p.getName(), p.getMembers().stream().map(m -> MemberView.of(m, cuts)).toList(),
                    PoolService.totalShare(p, today).toPlainString(), PoolService.balanced(p, today));
        }
    }

    private final PoolService service;
    private final AccessService access;

    public PoolController(PoolService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** The sheet's pools, by name. */
    @GetMapping
    public List<PoolView> list(@PathVariable String sheetId) {
        List<Pool> pools = service.list(sheetId);
        LocalDate today = service.today(sheetId);
        Map<Long, BigDecimal> cuts = PoolService.allCuts(pools, service.pot(sheetId), today);
        return pools.stream().map(p -> PoolView.of(p, cuts, today)).toList();
    }

    /** Add a pool to the sheet. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PoolView add(@PathVariable String sheetId, @Valid @RequestBody PoolRequest request) {
        access.requireEditor(sheetId, request.user());
        return view(sheetId, service.add(sheetId, request.name(), request.user()).getId());
    }

    /** Add a member (a person or another pool) to the named pool. */
    @PostMapping("/{pool}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public PoolView addMember(@PathVariable String sheetId, @PathVariable String pool,
            @Valid @RequestBody MemberRequest request) {
        access.requireEditor(sheetId, request.user());
        Pool saved = service.addMember(sheetId, pool, request.personId(), request.memberPool(),
                request.shareValue(), request.from(), request.to(), request.user());
        return view(sheetId, saved.getId());
    }

    /** One pool as it stands now, its cuts worked out across the sheet's pools. */
    private PoolView view(String sheetId, long poolId) {
        return list(sheetId).stream().filter(v -> v.id() == poolId).findFirst().orElseThrow();
    }
}
