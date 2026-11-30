package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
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

    /** A pool to add, by the signed-in user; a blank or taken name is refused by the service. */
    public record PoolRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String name) {
    }

    /** A member to add to the named pool with a share percent, by the signed-in user: a person
     *  (personId) or another pool (memberPool, its name). */
    public record MemberRequest(@NotBlank @Size(max = 200) String user, @Size(max = 200) String pool,
            Long personId, @Size(max = 200) String memberPool, @Size(max = 40) String share,
            @Size(max = 40) String from, @Size(max = 40) String to) {
    }

    /** A member: the person (null for a pool that is a member, named in memberPool), their name, their share with two decimals, whether they are retired, and
     *  their cut of the pot with two decimals ('' when the pool is unbalanced or there is no pot). */
    public record MemberView(Long personId, String memberPool, String name, String share, boolean retired, String cut,
            String from, String to) {
        static MemberView of(PoolService.Member m) {
            return new MemberView(m.personId(), m.memberPool(), m.name(), m.share().setScale(2).toPlainString(), m.retired(),
                    m.cut() == null ? "" : m.cut().setScale(2).toPlainString(),
                    m.from() == null ? null : m.from().toString(), m.to() == null ? null : m.to().toString());
        }
    }

    /** A pool: its name, members, the total of its counted shares, whether that is exactly 100.00,
     *  and whether it is a crew (its members kept from the crew). */
    public record PoolView(String name, List<MemberView> members, String totalShare, boolean balanced, boolean crew) {
        static PoolView of(PoolService.Listed p) {
            return new PoolView(p.name(), p.members().stream().map(MemberView::of).toList(),
                    p.totalShare().setScale(2).toPlainString(), p.balanced(), p.crew());
        }
    }

    /** The pool added: its name. */
    public record AddedPool(String name) {
    }

    private final PoolService service;

    public PoolController(PoolService service) {
        this.service = service;
    }

    @GetMapping
    public List<PoolView> list(@PathVariable String sheetId) {
        return service.list(sheetId.trim()).stream().map(PoolView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AddedPool add(@PathVariable String sheetId, @Valid @RequestBody PoolRequest request) {
        return new AddedPool(service.add(sheetId.trim(), request.user().trim(), request.name()).getName());
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(@PathVariable String sheetId, @Valid @RequestBody MemberRequest request) {
        service.addMember(sheetId.trim(), request.user().trim(), request.pool(), request.personId(),
                request.memberPool(), request.share(), request.from(), request.to());
    }
}
