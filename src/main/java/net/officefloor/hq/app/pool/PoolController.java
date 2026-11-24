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
     *  whether a person is retired (their share counts toward the total but is left out of the cuts, spread over the others), and its cut of the pool's pot
     *  (null: none, the pool is unbalanced or has no pot, or the member's dates do not include the
     *  sheet's today), its from-date and to-date (null: none), and whether those include today. */
    public record MemberView(long id, Long personId, Long memberPoolId, String name, String share, boolean retired,
                             String cut, String from, String to, boolean active) {
        static MemberView of(PoolService.MemberLine m) {
            return new MemberView(m.member().getId(), m.member().getPersonId(), m.member().getMemberPoolId(),
                    m.name(), m.member().getShare().toPlainString(), m.person() != null && m.person().isRetired(),
                    m.cut() == null ? null : m.cut().toPlainString(),
                    m.member().getFromDate() == null ? null : m.member().getFromDate().toString(),
                    m.member().getToDate() == null ? null : m.member().getToDate().toString(), m.active());
        }
    }

    /** A pool with its members, the total of their counted shares, whether that is exactly 100.00,
     *  and whether it is a crew's pool (its members are the crew's; none are added to it, and it is
     *  not a member of another pool). */
    public record PoolView(long id, String name, List<MemberView> members, String totalShare, boolean balanced,
                           boolean crew) {
        static PoolView of(PoolService.PoolLine p) {
            return new PoolView(p.pool().getId(), p.pool().getName(),
                    p.members().stream().map(MemberView::of).toList(), p.total().toPlainString(), p.balanced(),
                    p.pool().isCrew());
        }
    }

    public record AddedPool(long id, String name) {}

    public record AddedMember(long id, Long personId, Long memberPoolId, String share) {}

    /** The name: required (not blank once trimmed), one line. */
    public record PoolRequest(@NotBlank @Size(max = 200) @Pattern(regexp = "[^\\r\\n]*") String name) {}

    /** The person, or the pool (memberPoolId), and the share percent (two decimals, checked by the
     *  service), with an optional from-date and to-date (yyyy-mm-dd); exactly one of personId and memberPoolId is given. */
    public record MemberRequest(Long personId, Long memberPoolId, @NotBlank @Size(max = 20) String share,
                                @Size(max = 20) String from, @Size(max = 20) String to) {}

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
        PoolMember m = service.addMember(sheetId, user.trim(), poolId, body.personId(), body.memberPoolId(), body.share(),
                body.from(), body.to());
        return new AddedMember(m.getId(), m.getPersonId(), m.getMemberPoolId(), m.getShare().toPlainString());
    }
}
