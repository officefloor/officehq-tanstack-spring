package net.officefloor.hq.app.setting;

import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's policy versions as shown by the policy viewer: each with the count of the sheet's claims
 *  whose policy version it is (the version in force on the claim's date). */
@Service
public class PolicyViewService {

    /** A policy version and how many of the sheet's claims have it as their policy version. */
    public record Line(PolicyVersion version, long claims) {
    }

    private final DatedSettings dated;
    private final ClaimRepository claims;

    public PolicyViewService(DatedSettings dated, ClaimRepository claims) {
        this.dated = dated;
        this.claims = claims;
    }

    /** The sheet's policy versions, oldest first, each with its claim count. A claim's policy version is
     *  the number of versions in force on its date (those with no from-date, or one on or before it). */
    @Transactional(readOnly = true)
    public List<Line> lines(String sheetId) {
        List<PolicyVersion> versions = dated.policyVersions(sheetId);
        long[] counts = new long[versions.size() + 1];
        for (Claim c : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            LocalDate date = c.getDate();
            int n = (int) versions.stream().filter(v -> v.countsOn(date)).count();
            counts[n]++;
        }
        return versions.stream().map(v -> new Line(v, v.getNumber() < counts.length ? counts[v.getNumber()] : 0))
                .toList();
    }
}
