package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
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

    /** A member as the pool's row sends it: a person of the sheet and a share percent (two decimals at most). */
    public record MemberRequest(@NotNull Long personId,
            @NotNull @Pattern(regexp = "\\s*\\d{1,3}(\\.\\d{1,2})?\\s*") String share,
            @NotBlank @Size(max = 200) String user) {

        BigDecimal shareValue() {
            return new BigDecimal(share.strip());
        }
    }

    /** A member as the screen shows it: the share always carries two decimals; the cut of the pot (two decimals) is null when none. */
    public record MemberView(long id, long personId, String name, String share, boolean retired, String cut) {
        static MemberView of(PoolMember m, Map<Long, BigDecimal> cuts) {
            BigDecimal cut = cuts.get(m.getId());
            return new MemberView(m.getId(), m.getPerson().getId(), m.getPerson().getName(),
                    m.getShare().setScale(2).toPlainString(), m.getPerson().isRetired(),
                    cut == null ? null : cut.setScale(2).toPlainString());
        }
    }

    /** A pool as the screen shows it: its members with their cuts of the sheet's pot, total share (a retired member's as 0.00) and whether balanced. */
    public record PoolView(long id, String name, List<MemberView> members, String totalShare, boolean balanced) {
        static PoolView of(Pool p, BigDecimal pot) {
            Map<Long, BigDecimal> cuts = PoolService.cuts(p, pot);
            return new PoolView(p.getId(), p.getName(), p.getMembers().stream().map(m -> MemberView.of(m, cuts)).toList(),
                    PoolService.totalShare(p).toPlainString(), PoolService.balanced(p));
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
        BigDecimal pot = service.pot(sheetId);
        return pools.stream().map(p -> PoolView.of(p, pot)).toList();
    }

    /** Add a pool to the sheet. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PoolView add(@PathVariable String sheetId, @Valid @RequestBody PoolRequest request) {
        access.requireEditor(sheetId, request.user());
        return PoolView.of(service.add(sheetId, request.name(), request.user()), service.pot(sheetId));
    }

    /** Add a member to the named pool. */
    @PostMapping("/{pool}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public PoolView addMember(@PathVariable String sheetId, @PathVariable String pool,
            @Valid @RequestBody MemberRequest request) {
        access.requireEditor(sheetId, request.user());
        return PoolView.of(service.addMember(sheetId, pool, request.personId(), request.shareValue(), request.user()),
                service.pot(sheetId));
    }
}
