package net.officefloor.hq.app.sheet;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.history.HistoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads a sheet's policy versions, each with how many of its claims it is the policy version of. */
@Service
public class PolicyVersionService {

    /** One policy version: its number, from-date (null: counts always), the key changed and the
     *  value it was set to (null when not recorded), and how many claims have it as their policy
     *  version (the version in force on a claim's date, see {@link Sheet#policyVersionOn}). */
    public record VersionCount(int number, LocalDate from, String key, String value, long claims) {
    }

    private final SheetRepository sheetRepository;
    private final ClaimRepository claimRepository;
    private final HistoryService history;

    public PolicyVersionService(SheetRepository sheetRepository, ClaimRepository claimRepository,
            HistoryService history) {
        this.sheetRepository = sheetRepository;
        this.claimRepository = claimRepository;
        this.history = history;
    }

    /** The sheet's policy versions, oldest first, as it stands now. */
    @Transactional(readOnly = true)
    public List<VersionCount> versions(String sheetId) {
        return sheetRepository.findById(sheetId)
                .map(s -> count(s, claimRepository.findBySheetIdOrderByListSeqDescIdDesc(sheetId)))
                .orElse(List.of());
    }

    /** The sheet's policy versions, oldest first, as it stood at the end of {@code day}. */
    @Transactional(readOnly = true)
    public List<VersionCount> versionsAsOf(String sheetId, LocalDate day) {
        Sheet sheet = history.sheetAsOf(sheetId, day);
        if (sheet == null) {
            return List.of();
        }
        return count(sheet, history.listAsOf(sheetId, Claim.class, day));
    }

    private static List<VersionCount> count(Sheet sheet, List<Claim> claims) {
        Map<Integer, Long> byVersion = claims.stream()
                .collect(Collectors.groupingBy(c -> sheet.policyVersionOn(c.getDate()), Collectors.counting()));
        return sheet.getPolicyVersions().stream()
                .sorted(Comparator.comparingInt(PolicyVersion::getNumber))
                .map(v -> new VersionCount(v.getNumber(), v.getFrom(), v.getKey(), v.getValue(),
                        byVersion.getOrDefault(v.getNumber(), 0L)))
                .toList();
    }
}
