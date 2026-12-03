package net.officefloor.hq.app.pools;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** List the sheet's pools (each member with its cut at the end of each ended period), add one, and add a member to one. Signed-in only. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/pools")
public class PoolController {

    private final PoolService pools;
    private final PoolHistoryService history;
    private final CurrentUser currentUser;

    public PoolController(PoolService pools, PoolHistoryService history, CurrentUser currentUser) {
        this.pools = pools;
        this.history = history;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<PoolView> list(@PathVariable String sheetId, HttpSession session) {
        currentUser.require(session);
        return history.views(sheetId);
    }

    /** Add a pool; a blank name is 400, one already used 409. */
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@PathVariable String sheetId, @RequestBody PoolRequest request, HttpSession session) {
        String user = currentUser.require(session);
        pools.add(sheetId, user, request.name());
    }

    /**
     * Add a member, a person or a pool; a bad share, a date that is not one or a to-date before the from-date is 400, a person already in the pool 409, a pool
     * already a member of one, or one that would loop or nest more than three deep 409, an unknown
     * one 404.
     */
    @PostMapping("/{poolId}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(@PathVariable String sheetId, @PathVariable Long poolId,
            @RequestBody PoolMemberRequest request, HttpSession session) {
        String user = currentUser.require(session);
        pools.addMember(sheetId, user, poolId, request.personId(), request.poolId(), request.share(),
                request.from(), request.to());
    }
}
