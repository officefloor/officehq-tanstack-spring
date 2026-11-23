package net.officefloor.hq.app.export;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.PolicyVersions;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The policy export: a header line {@code version,from,key,value,claims,due-total}, then one line
 * per policy version, oldest first, as the policy viewer shows it (from blank: from the start;
 * value blank for none), with the count of the sheet's claims whose version it is (their date's
 * version in force, whatever their status) and the sum of the dues, as the claims show them, of
 * those of them that count in the live totals (skipping unknown ones; 0.00 with none). Quoting and
 * line ends as the people export.
 */
@Service
public class PolicyExportService {

    private final ClaimService claims;
    private final PersonService people;
    private final DueService dues;
    private final SheetService sheets;

    public PolicyExportService(ClaimService claims, PersonService people, DueService dues, SheetService sheets) {
        this.claims = claims;
        this.people = people;
        this.dues = dues;
        this.sheets = sheets;
    }

    @Transactional(readOnly = true)
    public String csv(String sheet) {
        PolicyVersions policies = claims.policyVersions(sheet);
        DueService.Dues d = dues.dues(sheet);
        LocalDate today = sheets.today(sheet);
        Map<Long, Person> personOf = new HashMap<>();
        for (Person p : people.list(sheet)) {
            personOf.put(p.getId(), p);
        }
        int[] counts = new int[policies.current() + 1];
        BigDecimal[] totals = new BigDecimal[policies.current() + 1];
        java.util.Arrays.fill(totals, BigDecimal.ZERO.setScale(2));
        for (Claim c : claims.list(sheet)) {
            int version = policies.on(c.getDate());
            counts[version]++;
            BigDecimal due = d.claims().get(c.getId());
            if (due != null && ClaimService.counts(c, personOf.get(c.getPersonId()), today)) {
                totals[version] = totals[version].add(due);
            }
        }
        StringBuilder out = new StringBuilder("version,from,key,value,claims,due-total\n");
        List<PolicyVersions.Version> versions = policies.versions();
        for (int i = 0; i < versions.size(); i++) {
            PolicyVersions.Version v = versions.get(i);
            out.append(i + 1).append(',')
                    .append(v.from() == null ? "" : v.from().toString()).append(',')
                    .append(PeopleExportService.field(v.key())).append(',')
                    .append(PeopleExportService.field(v.value() == null ? "" : v.value())).append(',')
                    .append(counts[i + 1]).append(',')
                    .append(totals[i + 1].setScale(2).toPlainString())
                    .append('\n');
        }
        return out.toString();
    }
}
