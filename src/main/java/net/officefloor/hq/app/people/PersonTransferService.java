package net.officefloor.hq.app.people;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claims.Claim;
import net.officefloor.hq.app.claims.ClaimCommentRepository;
import net.officefloor.hq.app.claims.ClaimLineRepository;
import net.officefloor.hq.app.claims.ClaimLogEntry;
import net.officefloor.hq.app.claims.ClaimLogRepository;
import net.officefloor.hq.app.claims.ClaimRepository;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.claims.ClaimStatus;
import net.officefloor.hq.app.claims.RetiredNumber;
import net.officefloor.hq.app.claims.RetiredNumberRepository;
import net.officefloor.hq.app.claims.SheetTag;
import net.officefloor.hq.app.claims.SheetTagRepository;
import net.officefloor.hq.app.pools.PoolMemberRepository;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.settings.Role;
import net.officefloor.hq.app.settings.SettingService;
import net.officefloor.hq.app.sheet.SheetArchiveService;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.statements.StatementRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A steward transfers a person to another sheet by id. The person arrives there with every grade they were given,
 * their terms, contact and aliases, and their claims with status, dates, notes, tags, comments, frozen figures and
 * logs and any figure a statement bound them to; each numbered claim takes the next number of the other sheet, in the order the claims were opened (the sheet's
 * today when each was opened, then the order they were added). References and settle batches are not carried, nor are
 * statements or holds. The person leaves this sheet entirely: patron links (either
 * way), pool memberships and watches are dropped. When a name or alias of theirs is already a name or alias on the
 * other sheet, they merge on arrival into the person holding it, exactly as a merge does: their claims follow the
 * other's in the order they were added, keeping figures a statement bound; their statements become the other's,
 * listed before the other's own; their name and aliases become the other's aliases; their contact and holds are
 * dropped.
 */
@Service
public class PersonTransferService {

    private final PersonRepository people;
    private final PersonAliasRepository aliases;
    private final PersonPatronRepository patrons;
    private final PersonWatchRepository watches;
    private final ClaimRepository claims;
    private final ClaimService claimService;
    private final ClaimLogRepository log;
    private final ClaimCommentRepository comments;
    private final ClaimLineRepository lines;
    private final RetiredNumberRepository retired;
    private final SheetTagRepository sheetTags;
    private final StatementRepository statements;
    private final PoolMemberRepository poolMembers;
    private final SheetService sheets;
    private final SheetArchiveService archives;
    private final SettingService settings;
    private final Rollup rollup;
    private final ApplicationEventPublisher events;

    public PersonTransferService(PersonRepository people, PersonAliasRepository aliases, PersonPatronRepository patrons,
                                 PersonWatchRepository watches, ClaimRepository claims, ClaimService claimService,
                                 ClaimLogRepository log, ClaimCommentRepository comments,
                                 RetiredNumberRepository retired, SheetTagRepository sheetTags,
                                 StatementRepository statements, PoolMemberRepository poolMembers, SheetService sheets,
                                 SheetArchiveService archives, SettingService settings, Rollup rollup,
                                 ApplicationEventPublisher events, ClaimLineRepository lines) {
        this.lines = lines;
        this.people = people;
        this.aliases = aliases;
        this.patrons = patrons;
        this.watches = watches;
        this.claims = claims;
        this.claimService = claimService;
        this.log = log;
        this.comments = comments;
        this.retired = retired;
        this.sheetTags = sheetTags;
        this.statements = statements;
        this.poolMembers = poolMembers;
        this.sheets = sheets;
        this.archives = archives;
        this.settings = settings;
        this.rollup = rollup;
        this.events = events;
    }

    /** Transfer the person to the sheet {@code toSheet}. Refused (403, nothing written) when the user is not a
     *  steward; (409) for this sheet's own id, a retired person, an archived other sheet, a name or alias of theirs
     *  used elsewhere in the other sheet's tree, or a contact of theirs already on the other sheet. A name or alias of
     *  theirs already on the other sheet (as names are compared) merges them on arrival into the person there, exactly
     *  as a merge does; refused (409) when that matches more than one person there, or a retired one. */
    @Transactional
    public void transfer(String sheetId, String user, long id, String toSheet) {
        move(sheetId, user, id, toSheet);
    }

    /** The transfer; true when the person arrived as themselves (not merged on arrival). */
    private boolean move(String sheetId, String user, long id, String toSheet) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward transfers a person");
        }
        String to = toSheet == null ? "" : toSheet.trim();
        if (to.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a sheet id is required");
        if (to.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a person cannot be transferred to their own sheet");
        }
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (person.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a retired person cannot be transferred");
        }
        sheets.load(to, user);
        if (archives.isArchived(to)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the other sheet is archived");
        }
        sheets.lock(to);
        List<PersonAlias> theirAliases = aliases.findByPersonIdOrderByIdAsc(person.getId());
        List<String> names = new ArrayList<>();
        names.add(person.getName());
        theirAliases.forEach(a -> names.add(a.getAlias()));
        // a name or alias of theirs already there (as names are compared) names the one they merge into on arrival
        java.util.Set<String> keys = new java.util.HashSet<>();
        names.forEach(n -> keys.add(key(n)));
        java.util.Set<Long> matched = new java.util.TreeSet<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(to)) {
            if (keys.contains(key(p.getName()))) matched.add(p.getId());
        }
        for (PersonAlias a : aliases.findBySheetIdOrderByIdAsc(to)) {
            if (keys.contains(key(a.getAlias()))) matched.add(a.getPersonId());
        }
        if (matched.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the name matches more than one person there");
        }
        for (String n : names) {
            if (treeUses(to, person.getId(), n)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "name already on the other sheet");
            }
        }
        Person into = null;
        if (!matched.isEmpty()) {
            into = people.lockByIdAndSheetId(matched.iterator().next(), to)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such person there"));
            if (into.isRetired()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a retired person cannot be merged");
            }
        } else if (person.getContact() != null && people.contactInUse(to, person.getContact(), null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "contact already on the other sheet");
        }

        Rollup.Snapshot beforeHere = rollup.snapshot(sheetId);
        Rollup.Snapshot beforeThere = rollup.snapshot(to);

        // what leaves this sheet with the person: patron links, pool memberships and watches dropped; their statements
        // go to the one they merge into on arrival, else are dropped
        patrons.deleteAll(patrons.findBySheetIdOrderByIdAsc(sheetId).stream()
                .filter(pp -> pp.getPersonId().equals(person.getId()) || pp.getPatronId().equals(person.getId()))
                .toList());
        patrons.flush();
        poolMembers.deleteAll(poolMembers.findByPersonIdOrderByIdAsc(person.getId()));
        poolMembers.flush();
        if (into != null) {
            statements.handOver(sheetId, person.getId(), to, into.getId());
            statements.dropAway(person.getId(), null);
        } else {
            // left behind (not listed) so that undoing the transfer brings them back; any left on a sheet before
            // that is not where they are going are dropped
            statements.dropAway(person.getId(), to);
            List<net.officefloor.hq.app.statements.Statement> left =
                    statements.findBySheetIdAndPersonIdOrderByPlaceAscIdAsc(sheetId, person.getId());
            left.forEach(s -> s.setAway(true));
            statements.saveAllAndFlush(left);
        }
        watches.deleteAll(watches.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, person.getId()));
        watches.flush();

        // the claims: moved with their logs and comments; numbered ones renumbered there in the order they were opened
        List<Claim> moved = claims.findBySheetIdAndPersonIdOrderByIdAsc(sheetId, person.getId());
        Map<Long, LocalDate> openedOn = new HashMap<>();
        Map<Long, String> oldNumbers = new HashMap<>();
        List<String> tags = new ArrayList<>();
        for (Claim c : moved) {
            List<ClaimLogEntry> entries = log.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId());
            openedOn.put(c.getId(), entries.stream().filter(e -> e.getStatus() != ClaimStatus.DRAFT && e.getStatus() != ClaimStatus.DELETED)
                    .map(ClaimLogEntry::getOnDate).findFirst().orElse(LocalDate.MAX));
            entries.forEach(e -> e.transferTo(to));
            log.saveAll(entries);
            var notes = comments.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId());
            notes.forEach(n -> n.transferTo(to));
            comments.saveAll(notes);
            var itsLines = lines.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId());
            itsLines.forEach(l -> l.transferTo(to));
            lines.saveAll(itsLines);
            if (c.getNumber() != null) {
                oldNumbers.put(c.getId(), c.getNumber());
                // a number given within a period here is never given out here again
                if (c.getNumberSeq() != null) {
                    retired.save(new RetiredNumber(sheetId, c.getNumberSeq(), c.getNumberInSeq()));
                }
            }
            tags.addAll(c.getTags());
            c.transferTo(to);
        }
        claims.saveAllAndFlush(moved);
        log.flush();
        comments.flush();
        lines.flush();
        retired.flush();

        Map<String, String> renumbered = new HashMap<>();
        List<Claim> numbered = moved.stream().filter(c -> oldNumbers.containsKey(c.getId()))
                .sorted(Comparator.comparing((Claim c) -> openedOn.get(c.getId())).thenComparing(Claim::getId))
                .toList();
        for (Claim c : numbered) {
            claimService.numberTransferred(to, c);
            claims.saveAndFlush(c);
            renumbered.put(oldNumbers.get(c.getId()), c.getNumber());
        }
        // a correction or split part names the claim it corrects or was split from by its number there
        for (Claim c : moved) {
            if (c.getCorrects() != null) c.setCorrects(renumbered.get(c.getCorrects()));
            if (c.getSplitFrom() != null) c.setSplitFrom(renumbered.get(c.getSplitFrom()));
        }
        claims.saveAllAndFlush(moved);
        // a person arriving as themselves brings their own tags too
        if (into == null) tags.addAll(person.getTags());
        for (String t : tags.stream().distinct().toList()) {
            if (!sheetTags.existsBySheetIdAndTag(to, t)) sheetTags.saveAndFlush(new SheetTag(to, t));
        }

        if (into == null) {
            // the person and their aliases
            theirAliases.forEach(a -> a.transferTo(to));
            aliases.saveAllAndFlush(theirAliases);
            person.transferTo(to, people.nextPosition(to), sheets.today(to));
            Person saved = people.saveAndFlush(person);

            events.publishEvent(PersonChanged.transferredOut(user, sheetId, saved, to));
            rollup.audit(sheetId, user, beforeHere);
            events.publishEvent(PersonChanged.transferredIn(user, saved, sheetId));
            rollup.audit(to, user, beforeThere);
            return true;
        }

        // merged on arrival, exactly as a merge: the claims go after the other's own in the order they were added,
        // each keeping any figure a statement bound; their statements went before the other's own; the arriving name, then their aliases, become the other's
        // aliases; their contact and holds are dropped and they leave this sheet
        for (Claim c : moved) c.mergeInto(into.getId(), claims.nextListed());
        claims.saveAllAndFlush(moved);
        aliases.deleteAll(theirAliases);
        aliases.flush();
        String name = person.getName();
        people.delete(person);
        people.flush();
        aliases.saveAndFlush(new PersonAlias(to, into.getId(), name));
        for (PersonAlias a : theirAliases) aliases.saveAndFlush(new PersonAlias(to, into.getId(), a.getAlias()));

        events.publishEvent(PersonChanged.transferredOut(user, sheetId, person, to));
        rollup.audit(sheetId, user, beforeHere);
        events.publishEvent(PersonChanged.arrived(user, to, name, sheetId));
        events.publishEvent(PersonChanged.merged(user, person, into));
        rollup.audit(to, user, beforeThere);
        return false;
    }

    /** Undo the transfer that brought the person to this sheet: a steward, on the same sheet-today they arrived,
     *  transfers them back to the sheet they came from, exactly as a transfer does, and this sheet then writes
     *  PERSON_TRANSFER_UNDONE (and its totals). Refused (403) for anyone but a steward; (409) for a person who did not
     *  arrive by transfer, or any later day. Nothing is written when refused. */
    @Transactional
    public void undo(String sheetId, String user, long id) {
        sheets.load(sheetId, user);
        if (settings.roleOf(sheetId, user) != Role.STEWARD) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "only a steward undoes a transfer");
        }
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        String from = person.getOriginSheet();
        if (from == null || person.getOriginOn() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person did not arrive by transfer");
        }
        if (!person.getOriginOn().equals(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a transfer is undone only on the day it arrived");
        }
        String name = person.getName();
        if (move(sheetId, user, id, from)) statements.bringBack(from, id);
        events.publishEvent(PersonChanged.transferUndone(user, sheetId, name, from));
        rollup.auditTotals(sheetId, user);
    }

    /** Whether another sheet of {@code sheetId}'s tree uses the name as a name or alias of anyone but the person
     *  {@code exceptId} (ignoring case). */
    private static String key(String name) {
        return name == null ? "" : name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private boolean treeUses(String sheetId, long exceptId, String name) {
        String key = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (String other : settings.tree(sheetId)) {
            if (people.nameInUse(other, name, exceptId)) return true;
            if (aliases.findBySheetIdOrderByIdAsc(other).stream().anyMatch(a -> a.getPersonId() != exceptId
                    && a.getAlias().trim().toLowerCase(java.util.Locale.ROOT).equals(key))) return true;
        }
        return false;
    }
}
