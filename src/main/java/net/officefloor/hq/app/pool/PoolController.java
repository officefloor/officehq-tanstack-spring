package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
     *  sheet's today), its from-date and to-date (null: none), whether those include today, and its
     *  cut at the end of each period whose to-date is on or before the sheet's today, by period name
     *  (null: none then). */
    public record MemberView(long id, Long personId, Long memberPoolId, String name, String share, boolean retired,
                             String cut, String from, String to, boolean active, Map<String, String> cuts) {
        static MemberView of(PoolService.Listing listing, PoolService.PoolLine p, PoolService.MemberLine m) {
            Map<String, String> cuts = new LinkedHashMap<>();
            var key = new PoolService.MemberKey(p.pool().getId(), m.member().getId());
            for (String period : listing.periods()) {
                var cut = listing.history().getOrDefault(period, Map.of()).get(key);
                cuts.put(period, cut == null ? null : cut.toPlainString());
            }
            return new MemberView(m.member().getId(), m.member().getPersonId(), m.member().getMemberPoolId(),
                    m.name(), m.member().getShare().toPlainString(), m.person() != null && m.person().isRetired(),
                    m.cut() == null ? null : m.cut().toPlainString(),
                    m.member().getFromDate() == null ? null : m.member().getFromDate().toString(),
                    m.member().getToDate() == null ? null : m.member().getToDate().toString(), m.active(), cuts);
        }
    }

    /** A pool with its members, the total of their counted shares, whether that is exactly 100.00,
     *  and whether it is a crew's pool (its members are the crew's; none are added to it, and it is
     *  not a member of another pool), and the names of the periods whose to-date is on or before the
     *  sheet's today (in date order), each shown as a cut on every member's line. */
    public record PoolView(long id, String name, List<MemberView> members, String totalShare, boolean balanced,
                           boolean crew, List<String> periods) {
        static PoolView of(PoolService.Listing listing, PoolService.PoolLine p) {
            return new PoolView(p.pool().getId(), p.pool().getName(),
                    p.members().stream().map(m -> MemberView.of(listing, p, m)).toList(), p.total().toPlainString(),
                    p.balanced(), p.pool().isCrew(), listing.periods());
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
        PoolService.Listing listing = service.listWithHistory(sheetId, user.trim());
        return listing.lines().stream().map(p -> PoolView.of(listing, p)).toList();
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
