package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.rollup.RollupService;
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
    private final RollupService rollup;

    public PolicyVersionService(SheetRepository sheetRepository, ClaimRepository claimRepository,
            HistoryService history, RollupService rollup) {
        this.rollup = rollup;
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

    /** The sheet's policy versions as a CSV file, oldest first: version, from (blank: counts
     *  always), key, value (blank when not recorded), the count of claims it is the policy version
     *  of, and the due of those of them that count now added up (two decimals). */
    @Transactional(readOnly = true)
    public String csv(String sheetId) {
        StringBuilder out = new StringBuilder("version,from,key,value,claims,due-total\n");
        Sheet sheet = sheetRepository.findById(sheetId).orElse(null);
        if (sheet == null) {
            return out.toString();
        }
        List<Claim> claims = claimRepository.findBySheetIdOrderByListSeqDescIdDesc(sheetId);
        Map<Long, BigDecimal> dues = rollup.claimDues(sheetId);
        Map<Integer, Long> counts = new java.util.HashMap<>();
        Map<Integer, BigDecimal> totals = new java.util.HashMap<>();
        for (Claim c : claims) {
            int version = sheet.policyVersionOn(c.getDate());
            counts.merge(version, 1L, Long::sum);
            BigDecimal due = dues.get(c.getId());
            if (due != null) {
                totals.merge(version, due, BigDecimal::add);
            }
        }
        sheet.getPolicyVersions().stream()
                .sorted(Comparator.comparingInt(PolicyVersion::getNumber))
                .forEach(v -> out.append(v.getNumber()).append(',')
                        .append(v.getFrom() == null ? "" : v.getFrom().toString()).append(',')
                        .append(csvField(v.getKey())).append(',')
                        .append(csvField(v.getValue())).append(',')
                        .append(counts.getOrDefault(v.getNumber(), 0L)).append(',')
                        .append(totals.getOrDefault(v.getNumber(), BigDecimal.ZERO)
                                .setScale(2, RoundingMode.HALF_EVEN).toPlainString())
                        .append('\n'));
        return out.toString();
    }

    /** A CSV field: wrapped in double quotes (inner quotes doubled) when it holds a comma, a quote
     *  or a line break. */
    private static String csvField(String value) {
        String v = value == null ? "" : value;
        return v.matches("(?s).*[\",\r\n].*") ? '"' + v.replace("\"", "\"\"") + '"' : v;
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
