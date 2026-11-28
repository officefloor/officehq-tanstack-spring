package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/pools")
@Validated
public class PoolController {

    /**
     * A member as the screen shows it: the person (or, poolId set and personId null, a pool), their
     * share with two decimals, and their cut of the pot (null: none); and their cut as it stood at the
     * end of each period whose to-date is on or before the sheet's today (earliest first).
     */
    public record MemberView(Long personId, Long poolId, String name, String share, boolean retired, String cut,
            String from, String to, List<PeriodCut> periodCuts) {
    }

    /** A member's cut at the end of a period (null: none then). */
    public record PeriodCut(String period, String cut) {
    }

    /**
     * A pool as the screen shows it: its members, total share (two decimals) and whether balanced;
     * {@code crew} is true for a crew shown as a pool (its id then the crew's).
     */
    public record PoolView(Long id, String name, boolean crew, List<MemberView> members, String totalShare,
            boolean balanced) {
        static PoolView of(PoolService.PoolState s, List<PoolHistoryService.PeriodCuts> history) {
            return new PoolView(s.id(), s.name(), s.crew() != null,
                    s.members().stream().map(m -> new MemberView(
                            m.person() == null ? null : m.person().getId(),
                            m.pool() == null ? null : m.pool().getId(),
                            m.person() == null ? m.pool().getName() : m.person().getName(),
                            m.share().toPlainString(), m.retired(),
                            m.cut() == null ? null : m.cut().toPlainString(),
                            m.from() == null ? null : m.from().toString(),
                            m.to() == null ? null : m.to().toString(),
                            history.stream().map(h -> new PeriodCut(h.period(), h.cut(s, m))).toList())).toList(),
                    s.total().toPlainString(), s.balanced());
        }
    }

    /** The add-pool form: a name (blank is refused by the service). */
    public record PoolForm(@NotNull @Size(max = 200) String name, @NotBlank @Size(max = 100) String by) {
    }

    /**
     * The add-member form: the person or (memberPoolId) the pool, the share as typed, and optional from-
     * and to-dates (yyyy-mm-dd; blank: unbounded), all checked by the service.
     */
    public record MemberForm(Long personId, Long memberPoolId, @Size(max = 20) String share,
            @Size(max = 20) String from, @Size(max = 20) String to, @NotBlank @Size(max = 100) String by) {
    }

    private final PoolService service;
    private final PoolHistoryService history;

    public PoolController(PoolService service, PoolHistoryService history) {
        this.service = service;
        this.history = history;
    }

    @GetMapping
    public List<PoolView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        String id = sheet.trim();
        List<PoolService.PoolState> states = service.list(id);
        List<PoolHistoryService.PeriodCuts> past = history.history(id);
        return states.stream().map(s -> PoolView.of(s, past)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@PathVariable @NotBlank @Size(max = 100) String sheet, @Valid @RequestBody PoolForm body) {
        service.add(sheet.trim(), body.name(), body.by().trim());
    }

    @PostMapping("/{poolId}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(@PathVariable @NotBlank @Size(max = 100) String sheet, @PathVariable Long poolId,
            @Valid @RequestBody MemberForm body) {
        service.addMember(sheet.trim(), poolId, body.personId(), body.memberPoolId(), body.share(),
                body.from(), body.to(), body.by().trim());
    }
}
