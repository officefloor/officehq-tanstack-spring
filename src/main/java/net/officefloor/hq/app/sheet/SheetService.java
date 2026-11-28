package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.history.HistoryService;
import net.officefloor.hq.app.person.PersonSnapshot;
import net.officefloor.hq.app.person.PersonSnapshotRepository;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final RollupService rollup;
    private final Audit audit;
    private final ClaimSequenceRepository sequences;
    private final SheetSettingRepository settings;
    private final ApplicationEventPublisher events;
    private final HistoryService history;
    private final PersonSnapshotRepository snapshots;
    private final PolicyVersionRepository policyVersions;

    /**
     * Published within the today change, once the new today is set and before its rollup lines: the
     * sheet's grace days (none: off) go with it.
     */
    public record TodayChanged(String sheetId, LocalDate today, Integer graceDays, String by) {
    }

    public SheetService(SheetRepository sheets, RollupService rollup, Audit audit,
            ClaimSequenceRepository sequences, SheetSettingRepository settings, ApplicationEventPublisher events,
            HistoryService history, PersonSnapshotRepository snapshots, PolicyVersionRepository policyVersions) {
        this.policyVersions = policyVersions;
        this.snapshots = snapshots;
        this.history = history;
        this.events = events;
        this.settings = settings;
        this.sequences = sequences;
        this.audit = audit;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    /** Load a sheet by id; an id never used before starts an empty sheet. */
    public Sheet load(String id) {
        return sheets.findById(id).orElseGet(() -> create(id));
    }

    /**
     * The sheet's descendants: its children (the sheets naming it as their parent), their children,
     * and so on down, nearest first.
     */
    @Transactional(readOnly = true)
    public java.util.List<String> descendants(String id) {
        java.util.List<String> found = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>(java.util.List.of(id));
        java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>(java.util.List.of(id));
        while (!queue.isEmpty()) {
            for (Sheet child : sheets.findByParentOrderByIdAsc(queue.poll())) {
                if (seen.add(child.getId())) {
                    found.add(child.getId());
                    queue.add(child.getId());
                }
            }
        }
        return found;
    }

    /**
     * The other sheets of the sheet's tree, among the sheets that exist: its ancestors (its parent, the
     * parent's parent, and so on up) followed by its descendants (see {@link #descendants}). The sheet
     * itself is not among them.
     */
    @Transactional(readOnly = true)
    public java.util.List<String> tree(String id) {
        java.util.LinkedHashSet<String> found = new java.util.LinkedHashSet<>();
        String at = sheets.findById(id).map(Sheet::getParent).orElse(null);
        while (at != null && !at.equals(id) && found.add(at)) {
            at = sheets.findById(at).map(Sheet::getParent).orElse(null);
        }
        found.removeIf(s -> sheets.findById(s).isEmpty());
        for (String d : descendants(id)) {
            if (!d.equals(id)) {
                found.add(d);
            }
        }
        return new java.util.ArrayList<>(found);
    }

    /**
     * Every sheet of the sheet's tree: its root (the topmost existing ancestor reached by following
     * parents, stopping at a cycle), and all the root's descendants. Includes the sheet itself.
     */
    @Transactional(readOnly = true)
    public java.util.Set<String> wholeTree(String id) {
        java.util.Set<String> up = new java.util.HashSet<>(java.util.List.of(id));
        String root = id;
        String at = sheets.findById(id).map(Sheet::getParent).orElse(null);
        while (at != null && up.add(at) && sheets.existsById(at)) {
            root = at;
            at = sheets.findById(at).map(Sheet::getParent).orElse(null);
        }
        java.util.Set<String> all = new java.util.LinkedHashSet<>();
        all.add(root);
        all.addAll(descendants(root));
        all.add(id);
        return all;
    }

    /** Whether the sheet is archived (a sheet never loaded is not). */
    @Transactional(readOnly = true)
    public boolean isArchived(String sheetId) {
        return sheets.findById(sheetId).map(Sheet::isArchived).orElse(false);
    }

    /** Whether a sheet id was ever used (loaded or written to). */
    @Transactional(readOnly = true)
    public boolean exists(String id) {
        return sheets.existsById(id);
    }

    /**
     * Start a sheet never used as a clone of another: it takes the other's today, policy date, period
     * numbering from-date and parent. Refused (409) when the id is already used.
     */
    @Transactional
    public Sheet createClone(String id, String from) {
        if (sheets.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the other sheet is already used");
        }
        Sheet source = load(from);
        Sheet clone = new Sheet(id);
        clone.cloneFrom(source);
        try {
            return sheets.saveAndFlush(clone);
        } catch (DataIntegrityViolationException raced) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the other sheet is already used");
        }
    }

    /** Archive the sheet: from then on every change to it is refused. */
    @Transactional
    public Sheet archive(String id, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        if (sheet.isArchived()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet is archived");
        }
        sheet.archive();
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SHEET_ARCHIVED", id, by);
        return saved;
    }

    /**
     * The sheet's today. Every date-dependent decision and every default date on a sheet comes from
     * here, never from the real clock.
     */
    public LocalDate today(String sheetId) {
        return load(sheetId).getToday();
    }

    /**
     * Change the sheet's today. With grace days set, every open period whose to-date plus the grace
     * days is before the new today is then closed (see {@link TodayChanged}). The sheet as it stands
     * before the change is recorded in its history, so a statement can be taken as of a past date,
     * and a SNAPSHOT line is written per person (in list order) with their due-total on the day left;
     * while the score log is on, a SCORE line per person (in list order) with their score on the day
     * left comes first.
     */
    @Transactional
    public Sheet setToday(String id, LocalDate today, String by) {
        Sheet sheet = load(id);
        RollupService.Snapshot before = rollup.snapshot(id);
        if (!today.equals(sheet.getToday())) {
            history.record(sheet, sheet.getToday(), today);
            // each person's due-total as it stood on the day being left, before any period closes
            LocalDate left = sheet.getToday();
            // while the score log is on, each person's score as it stood on the day being left
            if (settings(id).scoreLog()) {
                for (RollupService.Score sc : rollup.scores(id).values()) {
                    audit.change("SCORE", id, by, "name", sc.name(), "score", sc.score());
                }
            }
            for (var e : before.people().entrySet()) {
                RollupService.Figures f = e.getValue();
                snapshots.save(new PersonSnapshot(id, e.getKey(), left, f.dueTotal()));
                audit.change("SNAPSHOT", id, by, "name", f.name(), "due-total", f.dueTotal());
            }
        }
        sheet.setToday(today);
        Sheet saved = sheets.saveAndFlush(sheet);
        events.publishEvent(new TodayChanged(id, today, settings(id).graceDays(), by));
        rollup.report(id, by, before);
        return saved;
    }

    /**
     * The default date of a new claim (the claim form, the quick-add bar, a pasted line with a blank
     * date, a correction): the sheet's entry date while it is set, else the sheet's today.
     */
    @Transactional(readOnly = true)
    public LocalDate entryDefault(String sheetId) {
        LocalDate entry = settings(sheetId).entryDate();
        return entry != null ? entry : today(sheetId);
    }

    /** The sheet's default grade (not dated): the grade a new person gets from the quick-add bar or a blank-grade import line; none set: A. */
    @Transactional(readOnly = true)
    public String defaultGrade(String sheetId) {
        return settings(sheetId).defaultGrade();
    }

    /** The sheet's dated settings as the store holds them now. */
    @Transactional(readOnly = true)
    public Settings settings(String sheetId) {
        return new Settings(settings.findBySheetIdOrderByKeyAscFromAsc(sheetId));
    }

    /** The from-dates of the sheet's policy versions, in version order (none: in force always). */
    @Transactional(readOnly = true)
    public java.util.List<LocalDate> policyVersionFroms(String sheetId) {
        return policyVersions.findBySheetIdOrderByNumberAsc(sheetId).stream().map(PolicyVersion::getFrom).toList();
    }

    /** A policy version as shown: its number, from-date (none: from the start), key, value and claim count. */
    public record PolicyVersionLine(int version, LocalDate from, String key, String value, int claims) {
    }

    /**
     * The sheet's policy versions, oldest first, each with how many of the sheet's claims it is the policy
     * version of (the version in force on the claim's date).
     */
    @Transactional(readOnly = true)
    public java.util.List<PolicyVersionLine> policyVersionLines(String sheetId) {
        java.util.List<PolicyVersion> versions = policyVersions.findBySheetIdOrderByNumberAsc(sheetId);
        java.util.List<LocalDate> froms = versions.stream().map(PolicyVersion::getFrom).toList();
        int[] counts = new int[versions.size() + 1];
        for (LocalDate d : policyVersions.claimDates(sheetId)) {
            counts[Settings.policyVersionOn(froms, d)]++;
        }
        java.util.List<PolicyVersionLine> lines = new java.util.ArrayList<>();
        for (int i = 0; i < versions.size(); i++) {
            PolicyVersion v = versions.get(i);
            lines.add(new PolicyVersionLine(v.getNumber(), v.getFrom(), v.getKey(), v.getValue(), counts[i + 1]));
        }
        return lines;
    }

    /** The clerk limit for a grade in force on a date (a claim's date): the grade's own when set, else the sheet's; none means no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimitOn(String sheetId, String grade, LocalDate on) {
        return settings(sheetId).clerkLimitFor(grade, on);
    }

    /** The sheet's clerk limit in force on its today; none means no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId) {
        return settings(sheetId).clerkLimitOn(today(sheetId));
    }

    /** The clerk limit for a grade on the sheet's today: the grade's own when set, else the sheet's; none means no limit. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String sheetId, String grade) {
        return settings(sheetId).clerkLimitFor(grade, today(sheetId));
    }

    /** The sheet's proof threshold in force on a date (a claim's date); none means no threshold. */
    @Transactional(readOnly = true)
    public BigDecimal proofThreshold(String sheetId, LocalDate on) {
        return settings(sheetId).proofThresholdOn(on);
    }

    /** The sheet's proof kinds (not dated): each needs a proof on a claim above the proof threshold; none set: empty. */
    @Transactional(readOnly = true)
    public java.util.List<String> proofKinds(String sheetId) {
        return settings(sheetId).proofKinds();
    }

    /** The proof threshold for a grade on a date (a claim's date): the grade's own when set, else the sheet's; none means no threshold. */
    @Transactional(readOnly = true)
    public BigDecimal proofThreshold(String sheetId, String grade, LocalDate on) {
        return settings(sheetId).proofThresholdFor(grade, on);
    }

    /** The sheet's note threshold in force on a date (a claim's date); none means no threshold. */
    @Transactional(readOnly = true)
    public BigDecimal noteThreshold(String sheetId, LocalDate on) {
        return settings(sheetId).noteThresholdOn(on);
    }

    /** The sheet's review threshold in force on a date (none: no review). */
    @Transactional(readOnly = true)
    public BigDecimal reviewThreshold(String sheetId, LocalDate on) {
        return settings(sheetId).reviewThresholdOn(on);
    }

    /** The sheet's floor in force on a date: a claim's live due is at least it. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String sheetId, LocalDate on) {
        return settings(sheetId).floorOn(on);
    }

    /** The terms (days) for a grade on a sheet on a date: the grade's own in force then, else the sheet's. */
    @Transactional(readOnly = true)
    public int termsFor(String id, String grade, LocalDate on) {
        return settings(id).termsFor(grade, on);
    }

    /**
     * Record a dated setting's value (none: the setting's none — no clerk limit, no cap, a grade on the
     * sheet's terms) from a from-date (none given: the sheet's today), keeping the values already
     * recorded; a from-date already recorded has its value replaced. Figures move with it, except for
     * the clerk limit and the proof, note and review thresholds, which move none.
     */
    @Transactional
    public Sheet setDated(String id, String key, String value, LocalDate from, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        boolean figures = !Settings.CLERK_LIMIT.equals(key) && !Settings.PROOF_THRESHOLD.equals(key)
                && !Settings.NOTE_THRESHOLD.equals(key) && !Settings.REVIEW_THRESHOLD.equals(key) && !key.startsWith(Settings.PROOF_THRESHOLD + "-")
                && !key.startsWith(Settings.CLERK_LIMIT + "-");
        RollupService.Snapshot before = figures ? rollup.snapshot(id) : null;
        LocalDate on = from != null ? from : sheet.getToday();
        SheetSetting setting = settings.findBySheetIdAndKeyAndFrom(id, key, on)
                .orElseGet(() -> new SheetSetting(id, key, on));
        setting.setValue(value);
        settings.saveAndFlush(setting);
        if (Settings.POLICY_KEYS.contains(key)) {
            // the sheet row is locked: versions are numbered one after another
            int number = (int) policyVersions.countBySheetId(id) + 1;
            policyVersions.saveAndFlush(new PolicyVersion(id, number, key, on, value));
        }
        if (from != null) {
            audit.change("SETTING_CHANGED", id, by, "key", key, "value", value == null ? "" : value, "from", from);
        } else {
            audit.change("SETTING_CHANGED", id, by, "key", key, "value", value == null ? "" : value);
        }
        if (figures) {
            rollup.report(id, by, before);
        }
        return sheet;
    }

    /**
     * Record an undated setting's value (a permission matrix entry; blank: its standing rule), in force
     * on every date; it moves no figures — except the pot, whose cuts the cap covers.
     */
    @Transactional
    public Sheet setUndated(String id, String key, String value, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        RollupService.Snapshot before = Settings.POT.equals(key) ? rollup.snapshot(id) : null;
        SheetSetting setting = settings.findBySheetIdAndKeyAndFrom(id, key, Settings.UNDATED)
                .orElseGet(() -> new SheetSetting(id, key, Settings.UNDATED));
        setting.setValue(value);
        settings.saveAndFlush(setting);
        audit.change("SETTING_CHANGED", id, by, "key", key, "value", value == null ? "" : value);
        if (before != null) {
            rollup.report(id, by, before);
        }
        return sheet;
    }

    /**
     * Name the sheet's parent sheet (none: no parent), in force on every date and kept on the sheet row
     * (outside its history, so the as-of view shows it too): a grade with no rate in
     * force on a date on this sheet takes its parent's then, and so up the chain. Refused (nothing
     * written) when it is the sheet itself, a sheet never loaded, or a sheet that has this sheet as an
     * ancestor. Figures move with it.
     */
    @Transactional
    public Sheet setParent(String id, String parent, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        if (parent != null) {
            if (parent.equals(id)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a sheet cannot be its own parent");
            }
            if (sheets.findById(parent).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no such sheet");
            }
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String at = parent; at != null && seen.add(at);
                    at = sheets.findById(at).map(Sheet::getParent).orElse(null)) {
                if (at.equals(id)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "that sheet has this sheet as an ancestor");
                }
            }
        }
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setParent(parent);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "parent", "value", parent == null ? "" : parent);
        rollup.report(id, by, before);
        return saved;
    }

    /** Change the sheet's policy date (none: the sheet's today); live figures' rounding moves with it. */
    @Transactional
    public Sheet setPolicyDate(String id, LocalDate policyDate, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        RollupService.Snapshot before = rollup.snapshot(id);
        sheet.setPolicyDate(policyDate);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "policy-date", "value",
                policyDate == null ? "" : policyDate.toString());
        rollup.report(id, by, before);
        return saved;
    }

    /** Change the sheet's period numbering from-date (none: off). */
    @Transactional
    public Sheet setPeriodNumberingFrom(String id, LocalDate from, String by) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        sheet.setPeriodNumberingFrom(from);
        Sheet saved = sheets.saveAndFlush(sheet);
        audit.change("SETTING_CHANGED", id, by, "key", "period-numbering-from", "value",
                from == null ? "" : from.toString());
        return saved;
    }

    /** Whether a claim opened now on this sheet is numbered within its period. */
    public boolean periodNumberingInForce(String sheetId) {
        return load(sheetId).periodNumberingInForce();
    }

    /** Give out the sheet's next bulk settle batch number (1, 2, ...); the sheet row is locked until the caller's transaction ends. */
    @Transactional
    public long nextSettleBatch(String id) {
        load(id);
        Sheet sheet = sheets.findForUpdate(id).orElseThrow();
        long batch = sheet.takeNextSettleBatch();
        sheets.saveAndFlush(sheet);
        return batch;
    }

    /**
     * Give out the next number of one of the sheet's per-period sequences (1, 2, ...), with no gaps and
     * never reused; the sheet row is locked until the caller's transaction ends.
     */
    @Transactional
    public long nextSequenceNumber(String id, String seqKey) {
        load(id);
        sheets.findForUpdate(id).orElseThrow();
        ClaimSequence seq = sequences.findById(new ClaimSequence.Key(id, seqKey))
                .orElseGet(() -> new ClaimSequence(id, seqKey));
        long number = seq.takeNext();
        sequences.saveAndFlush(seq);
        return number;
    }

    /**
     * Give out the next claim number on a sheet. The sheets of a tree (the sheet, its ancestors and
     * their descendants) share one sheet-wide sequence: the number is the one after the last given
     * anywhere in the tree, never reused. Every sheet row of the tree is locked (in id order) until
     * the caller's transaction ends, so users opening claims at the same moment on any sheet of the
     * tree each get their own number.
     */
    @Transactional
    public long nextClaimNumber(String id) {
        load(id);
        java.util.TreeSet<String> tree = new java.util.TreeSet<>(wholeTree(id));
        long lastInTree = 0;
        Sheet sheet = null;
        for (String member : tree) {
            Sheet locked = sheets.findForUpdate(member).orElse(null);
            if (locked == null) {
                continue;
            }
            if (member.equals(id)) {
                sheet = locked;
            } else {
                lastInTree = Math.max(lastInTree, locked.getLastClaimNumber());
            }
        }
        if (sheet == null) {
            sheet = sheets.findForUpdate(id).orElseThrow();
        }
        long number = sheet.takeNextClaimNumberAfter(lastInTree);
        sheets.saveAndFlush(sheet);
        return number;
    }

    /**
     * Give out the next sheet-wide claim number within a fiscal year (1, 2, ... from the start of each
     * fiscal year). The sheets of a tree share one sequence per fiscal year: the number is the one after
     * the last given in that fiscal year anywhere in the tree, never reused. Every sheet row of the tree
     * is locked (in id order) until the caller's transaction ends.
     */
    @Transactional
    public long nextFiscalClaimNumber(String id, int fiscalYear) {
        load(id);
        String seqKey = "fy:" + fiscalYear;
        java.util.TreeSet<String> tree = new java.util.TreeSet<>(wholeTree(id));
        tree.add(id);
        long lastInTree = 0;
        for (String member : tree) {
            if (sheets.findForUpdate(member).isEmpty() || member.equals(id)) {
                continue;
            }
            lastInTree = Math.max(lastInTree, sequences.findById(new ClaimSequence.Key(member, seqKey))
                    .map(ClaimSequence::getLastNumber).orElse(0L));
        }
        ClaimSequence seq = sequences.findById(new ClaimSequence.Key(id, seqKey))
                .orElseGet(() -> new ClaimSequence(id, seqKey));
        long number = seq.takeNextAfter(lastInTree);
        sequences.saveAndFlush(seq);
        return number;
    }

    private Sheet create(String id) {
        try {
            return sheets.saveAndFlush(new Sheet(id));
        } catch (DataIntegrityViolationException raced) {
            // another user created it at the same moment
            return sheets.findById(id).orElseThrow(() -> raced);
        }
    }
}
