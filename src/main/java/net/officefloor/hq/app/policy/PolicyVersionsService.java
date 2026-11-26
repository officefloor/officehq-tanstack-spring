package net.officefloor.hq.app.policy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's policy versions: one line per version, oldest first,
 * {@code <version> <from or start> <key>=<value> <claims>}, where {@code start} stands for a version
 * with no from-date (it counts on every date), the value is blank when the change cleared the
 * setting, and {@code claims} counts the claims (DELETED ones left out) whose policy version it is
 * (the version in force on the claim's date). It only reads; it records nothing.
 */
@Service
public class PolicyVersionsService {

    private final SheetService sheets;
    private final ClaimRepository claims;

    public PolicyVersionsService(SheetService sheets, ClaimRepository claims) {
        this.sheets = sheets;
        this.claims = claims;
    }

    /**
     * One policy version with the ids of its claims (DELETED ones left out): those whose date it is the
     * version in force on.
     */
    public record VersionRow(int version, String from, String key, String value, List<Long> claimIds) {}

    /** The policy versions, oldest first, each with its claims' ids. It only reads; it records nothing. */
    @Transactional(readOnly = true)
    public List<VersionRow> rows(String sheetId) {
        Sheet sheet = sheets.get(sheetId);
        Map<Integer, List<Long>> ids = new HashMap<>();
        for (Claim c : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            if (c.getStatus() == ClaimStatus.DELETED || c.getDate() == null) continue;
            ids.computeIfAbsent(sheet.policyVersionOn(c.getDate()), k -> new ArrayList<>()).add(c.getId());
        }
        return sheet.getPolicyVersions().stream()
                .map(v -> new VersionRow(v.getNumber(), v.getFrom() == null ? "start" : v.getFrom().toString(),
                        v.getKey(), v.getValue() == null ? "" : v.getValue(),
                        ids.getOrDefault(v.getNumber(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<String> lines(String sheetId) {
        Sheet sheet = sheets.get(sheetId);
        Map<Integer, Integer> counts = new HashMap<>();
        for (Claim c : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            if (c.getStatus() == ClaimStatus.DELETED || c.getDate() == null) continue;
            counts.merge(sheet.policyVersionOn(c.getDate()), 1, Integer::sum);
        }
        return sheet.getPolicyVersions().stream()
                .map(v -> v.getNumber() + " " + (v.getFrom() == null ? "start" : v.getFrom().toString())
                        + " " + v.getKey() + "=" + (v.getValue() == null ? "" : v.getValue())
                        + " " + counts.getOrDefault(v.getNumber(), 0))
                .toList();
    }
}
