package net.officefloor.hq.app.claims;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetArchiveService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Opens the selected claims together. Each is opened in its own transaction, in list order — the people in the
 * order the list shows them, a person's claims newest first — so each takes the next number in that order. A claim
 * that cannot be opened (its status, a closed period, or not on the sheet) is left as it is and counted as refused;
 * its refusal writes nothing.
 */
@Service
public class BulkOpenService {

    /** How many of the selected claims were opened, and how many were refused. */
    public record Result(int opened, int refused) {}

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final ClaimService claimService;
    private final SettingService settings;
    private final SheetArchiveService archives;

    public BulkOpenService(ClaimRepository claims, PersonRepository people, ClaimService claimService,
                           SettingService settings, SheetArchiveService archives) {
        this.claims = claims;
        this.people = people;
        this.claimService = claimService;
        this.settings = settings;
        this.archives = archives;
    }

    public Result open(String sheetId, String user, Collection<Long> ids) {
        Set<Long> selected = Set.copyOf(ids);
        // a viewer's bulk action goes through with nothing done: every selected claim refused
        if (!settings.roleOf(sheetId, user).mayChange()) return new Result(0, selected.size());
        // on an archived sheet likewise
        if (archives.isArchived(sheetId)) return new Result(0, selected.size());
        int opened = 0;
        for (Claim c : inListOrder(sheetId, selected)) {
            try {
                claimService.changeStatus(sheetId, user, c.getId(), ClaimStatus.OPEN);
                opened++;
            } catch (ResponseStatusException refused) {
                // left as it is
            }
        }
        return new Result(opened, selected.size() - opened);
    }

    /** The selected claims on the sheet in list order: people as listed, a person's claims newest first. */
    List<Claim> inListOrder(String sheetId, Set<Long> selected) {
        Map<Long, Integer> personOrder = new HashMap<>();
        List<Person> listed = people.findBySheetIdOrderByPositionAscIdAsc(sheetId);
        for (int i = 0; i < listed.size(); i++) personOrder.put(listed.get(i).getId(), i);
        // claims come newest first; a stable sort by person keeps that order within each person
        List<Claim> ordered = new ArrayList<>(claims.findBySheetIdOrderByListedDesc(sheetId).stream()
                .filter(c -> selected.contains(c.getId())).toList());
        ordered.sort((a, b) -> Integer.compare(personOrder.getOrDefault(a.getPersonId(), Integer.MAX_VALUE),
                personOrder.getOrDefault(b.getPersonId(), Integer.MAX_VALUE)));
        return ordered;
    }
}
