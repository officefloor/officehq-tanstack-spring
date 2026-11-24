package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The sheet's pools: listing them, adding one, and adding a member to one. */
@RestController
@Validated
@RequestMapping("/api/sheets/{sheetId}/pools")
public class PoolController {

    /** A member: the person (personId) or the pool (memberPoolId) it is, its name, its share,
     *  whether a person is retired (their share then counts 0.00), and its cut of the pool's pot
     *  (null: none, the pool is unbalanced or has no pot). */
    public record MemberView(long id, Long personId, Long memberPoolId, String name, String share, boolean retired,
                             String cut) {
        static MemberView of(PoolService.MemberLine m) {
            return new MemberView(m.member().getId(), m.member().getPersonId(), m.member().getMemberPoolId(),
                    m.name(), m.member().getShare().toPlainString(), m.person() != null && m.person().isRetired(),
                    m.cut() == null ? null : m.cut().toPlainString());
        }
    }

    /** A pool with its members, the total of their counted shares, and whether that is exactly 100.00. */
    public record PoolView(long id, String name, List<MemberView> members, String totalShare, boolean balanced) {
        static PoolView of(PoolService.PoolLine p) {
            return new PoolView(p.pool().getId(), p.pool().getName(),
                    p.members().stream().map(MemberView::of).toList(), p.total().toPlainString(), p.balanced());
        }
    }

    public record AddedPool(long id, String name) {}

    public record AddedMember(long id, Long personId, Long memberPoolId, String share) {}

    /** The name: required (not blank once trimmed), one line. */
    public record PoolRequest(@NotBlank @Size(max = 200) @Pattern(regexp = "[^\\r\\n]*") String name) {}

    /** The person, or the pool (memberPoolId), and the share percent (two decimals, checked by the
     *  service); exactly one of personId and memberPoolId is given. */
    public record MemberRequest(Long personId, Long memberPoolId, @NotBlank @Size(max = 20) String share) {}

    private final PoolService service;

    public PoolController(PoolService service) {
        this.service = service;
    }

    @GetMapping
    public List<PoolView> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return service.list(sheetId, user.trim()).stream().map(PoolView::of).toList();
    }

    @PostMapping
    public AddedPool add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid PoolRequest body) {
        Pool p = service.add(sheetId, user.trim(), body.name());
        return new AddedPool(p.getId(), p.getName());
    }

    @PostMapping("/{poolId}/members")
    public AddedMember addMember(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9_.-]+") String sheetId,
            @PathVariable long poolId,
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @RequestBody @Valid MemberRequest body) {
        PoolMember m = service.addMember(sheetId, user.trim(), poolId, body.personId(), body.memberPoolId(), body.share());
        return new AddedMember(m.getId(), m.getPersonId(), m.getMemberPoolId(), m.getShare().toPlainString());
    }
}
