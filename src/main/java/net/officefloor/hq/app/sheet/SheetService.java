package net.officefloor.hq.app.sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.person.Grade;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SheetService {

    private final SheetRepository sheets;
    private final DatedSettingRepository dated;
    private final DatedSettingChangeRepository datedChanges;
    private final FiscalNumberRepository fiscalNumbers;
    private final net.officefloor.hq.app.grade.RetiredGradeRepository retiredGrades;

    private final net.officefloor.hq.app.grade.GradeCatalog gradeCatalog;

    public SheetService(SheetRepository sheets, DatedSettingRepository dated,
            DatedSettingChangeRepository datedChanges, FiscalNumberRepository fiscalNumbers,
            net.officefloor.hq.app.grade.RetiredGradeRepository retiredGrades,
            net.officefloor.hq.app.grade.GradeCatalog gradeCatalog) {
        this.retiredGrades = retiredGrades;
        this.gradeCatalog = gradeCatalog;
        this.sheets = sheets;
        this.dated = dated;
        this.datedChanges = datedChanges;
        this.fiscalNumbers = fiscalNumbers;
    }

    /** Loads the sheet with this id, starting an empty one if it was never loaded before. */
    @Transactional
    public Sheet load(String id, String user) {
        return sheets.findById(id).orElseGet(() -> {
            try {
                return sheets.saveAndFlush(new Sheet(id, user));
            } catch (DataIntegrityViolationException raced) {
                return sheets.findById(id).orElseThrow(() -> raced);
            }
        });
    }

    /**
     * The sheet's today. Every date-dependent decision and default date in the app uses this,
     * never the real clock.
     */
    @Transactional(readOnly = true)
    public LocalDate today(String id) {
        return sheets.findById(id).map(Sheet::getToday).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The default date of a new claim: the sheet's entry date when set, else the sheet's today. */
    @Transactional(readOnly = true)
    public LocalDate claimDateDefault(String id) {
        return sheets.findById(id).map(Sheet::claimDateDefault).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The sheet's dated settings (clerk limit, floor, terms, grade terms, late percent, cap). */
    @Transactional(readOnly = true)
    public DatedSettings settings(String id) {
        today(id); // refuses an unknown sheet
        return new DatedSettings(dated.findBySheetIdOrderByFromAsc(id));
    }

    /**
     * The sheet's dated settings as they stood after every value recorded while the sheet's today
     * was on or before the date: the values replayed in order, each replacing the one recorded for
     * the same key from the same date.
     */
    @Transactional(readOnly = true)
    public DatedSettings settingsAsOf(String id, LocalDate asOf) {
        today(id);
        java.util.Map<String, DatedSetting> byKey = new java.util.LinkedHashMap<>();
        for (DatedSettingChange c : datedChanges.findBySheetIdOrderByIdAsc(id)) {
            if (!c.getSetOn().isAfter(asOf)) {
                byKey.put(c.getKey() + "#" + c.getFrom(), new DatedSetting(id, c.getKey(), c.getFrom(), c.getValue()));
            }
        }
        return new DatedSettings(byKey.values().stream()
                .sorted(java.util.Comparator.comparing(DatedSetting::getFrom)).toList());
    }

    /**
     * The sheet's policy versions, in the order made: one for every change recorded to a policy
     * setting (in an as-of view, those recorded by then).
     */
    @Transactional(readOnly = true)
    public PolicyVersions policyVersions(String id) {
        today(id);
        java.util.List<PolicyVersions.Version> versions = new java.util.ArrayList<>();
        for (DatedSettingChange c : datedChanges.findBySheetIdOrderByIdAsc(id)) {
            if (PolicyVersions.KEYS.contains(c.getKey())) {
                versions.add(new PolicyVersions.Version(c.getFrom(), c.getKey(), c.getValue()));
            }
        }
        return new PolicyVersions(versions);
    }

    /**
     * Records a dated setting's value (null: blank) from the date, keeping the values already
     * recorded; a value already recorded from that date is replaced.
     */
    @Transactional
    public void record(String id, String key, LocalDate from, String value) {
        datedChanges.save(new DatedSettingChange(id, key, from, value, today(id)));
        DatedSetting s = dated.findBySheetIdAndKeyAndFrom(id, key, from).orElse(null);
        if (s == null) {
            dated.saveAndFlush(new DatedSetting(id, key, from, value));
        } else {
            s.setValue(value);
            dated.flush();
        }
    }

    /** The floor in force on the date: the least a claim of that date's live due can be. */
    @Transactional(readOnly = true)
    public BigDecimal floor(String id, LocalDate on) {
        return settings(id).floorOn(on);
    }

    /** The cap in force on the sheet's today: the most a person's due-total can be; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal cap(String id) {
        return settings(id).capOn(today(id));
    }

    /** The proof threshold in force on the date; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal proofThreshold(String id, LocalDate on) {
        return settings(id).proofThresholdOn(on);
    }

    /** The note threshold in force on the date; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal noteThreshold(String id, LocalDate on) {
        return settings(id).noteThresholdOn(on);
    }

    /** The clerk limit in force on the sheet's today; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String id) {
        return settings(id).clerkLimitOn(today(id));
    }

    /** The clerk limit in force on the date (a claim's own date) for a claim of the grade: the
     *  grade's own when one is in force, else the sheet's; null when there is none. */
    @Transactional(readOnly = true)
    public BigDecimal clerkLimit(String id, Grade grade, LocalDate on) {
        return settings(id).clerkLimitOn(grade, on);
    }

    /** The terms in force on the date for the grade: its own when in force, else the sheet's. */
    @Transactional(readOnly = true)
    public int terms(String id, Grade grade, LocalDate on) {
        return settings(id).termsOn(grade, on);
    }

    /** The late percent in force on the date: charged on an overdue claim's figure for every full 30 days overdue. */
    @Transactional(readOnly = true)
    public BigDecimal latePct(String id, LocalDate on) {
        return settings(id).latePctOn(on);
    }

    /** The sheet's policy date as set; null when blank. */
    @Transactional(readOnly = true)
    public LocalDate policyDateSet(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getPolicyDate();
    }

    /** The sheet's policy date in force: the one set, else the sheet's today. */
    @Transactional(readOnly = true)
    public LocalDate policyDate(String id) {
        return sheets.findById(id).map(Sheet::policyDateInForce).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /**
     * Gives out the sheet's next place in a fiscal year's sheet-wide series: the next after the last
     * given in that year anywhere in its tree, counting from 1 in each year, never reused. The tree
     * root's and the sheet's rows stay locked until the calling transaction ends.
     */
    @Transactional
    public int nextFiscalNumber(String id, String fiscalYear) {
        Sheet sheet = sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
        String root = lockTree(sheet);
        sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        int last = 0;
        for (String s : treeBelow(root)) {
            last = Math.max(last, fiscalNumbers.findBySheetIdAndFiscalYear(s, fiscalYear)
                    .map(FiscalNumber::getLastNumber).orElse(0));
        }
        FiscalNumber mine = fiscalNumbers.findBySheetIdAndFiscalYear(id, fiscalYear)
                .orElseGet(() -> new FiscalNumber(id, fiscalYear));
        int next = mine.giveAfter(last);
        fiscalNumbers.saveAndFlush(mine);
        return next;
    }

    /** Locks the root of the sheet's tree (the sheets of a tree share their numbering) and returns its id. */
    private String lockTree(Sheet sheet) {
        Sheet root = sheet;
        Set<String> seen = new HashSet<>(List.of(sheet.getId()));
        while (root.getParentId() != null && seen.add(root.getParentId())) {
            Sheet up = sheets.findById(root.getParentId()).orElse(null);
            if (up == null) {
                break;
            }
            root = up;
        }
        sheets.findForUpdate(root.getId());
        return root.getId();
    }

    /** The ids of the sheet and every sheet below it. */
    private Set<String> treeBelow(String root) {
        Deque<String> todo = new ArrayDeque<>(List.of(root));
        Set<String> tree = new java.util.LinkedHashSet<>();
        while (!todo.isEmpty()) {
            String next = todo.pop();
            if (!tree.add(next)) {
                continue;
            }
            for (Sheet child : sheets.findByParentIdOrderByIdAsc(next)) {
                todo.push(child.getId());
            }
        }
        return tree;
    }

    /** Gives out the sheet's next settle batch number: 1, 2, ... The sheet's row stays locked until the calling transaction ends. */
    @Transactional
    public int nextSettleBatch(String id) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        return sheet.nextSettleBatch();
    }

    /** The number of the sheet's last settle batch; null when there has been none (or the sheet is unknown). */
    @Transactional(readOnly = true)
    public Integer lastSettleBatch(String id) {
        return sheets.findById(id).map(Sheet::getLastSettleBatch).filter(n -> n > 0).orElse(null);
    }

    /** Whether a claim opened now is numbered within its period (the setting is a date and today is on or after it). */
    @Transactional(readOnly = true)
    public boolean numbersByPeriod(String id) {
        return sheets.findById(id).map(Sheet::numbersByPeriod).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** The most OPEN or PENDING claims a person may hold; null when blank (none). */
    @Transactional(readOnly = true)
    public Integer maxOpen(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getMaxOpen();
    }

    /** The sheet's review SLA in days; null when blank (none). */
    @Transactional(readOnly = true)
    public Integer pendingSla(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getPendingSla();
    }

    public Integer reviewSla(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getReviewSla();
    }

    /** The sheet's escalation gap in days; null when blank (off). */
    @Transactional(readOnly = true)
    public Integer escalateAfter(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getEscalateAfter();
    }

    /** The sheet's proof kinds, a comma separated list; null when blank (none). */
    @Transactional(readOnly = true)
    public String proofKinds(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getProofKinds();
    }

    /**
     * The grade a new quick-added or imported (blank grade) person takes: the sheet's default grade, A
     * when blank or when the default grade is retired on the sheet.
     */
    @Transactional(readOnly = true)
    public net.officefloor.hq.app.person.Grade defaultGrade(String id) {
        String g = sheets.findById(id).map(Sheet::getDefaultGrade).orElse(null);
        if (g == null) {
            return net.officefloor.hq.app.person.Grade.A;
        }
        if (!net.officefloor.hq.app.person.Grade.isCode(g)) {
            return net.officefloor.hq.app.person.Grade.A;
        }
        net.officefloor.hq.app.person.Grade grade = net.officefloor.hq.app.person.Grade.valueOf(g);
        return retiredGrades.existsBySheetIdAndGrade(id, grade) || !gradeCatalog.has(id, grade)
                ? net.officefloor.hq.app.person.Grade.A : grade;
    }

    /** The sheet's grace days; null when blank (off). */
    @Transactional(readOnly = true)
    public Integer graceDays(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getGraceDays();
    }

    /** The month (1 to 12) the sheet's fiscal year starts in. */
    @Transactional(readOnly = true)
    public int fiscalStartMonth(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getFiscalStartMonth();
    }

    /** The sheet's pot; null when blank (none). */
    @Transactional(readOnly = true)
    public BigDecimal pot(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getPot();
    }

    /** Whether the sheet's score log is on. */
    @Transactional(readOnly = true)
    public boolean scoreLog(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).isScoreLog();
    }

    /** The sheet's alert threshold; null when blank (off). */
    @Transactional(readOnly = true)
    public BigDecimal alertThreshold(String id) {
        return sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id)).getAlertThreshold();
    }

    /** The ids of the sheet's children: the sheets naming it as their parent. */
    @Transactional(readOnly = true)
    public List<String> children(String id) {
        return sheets.findByParentIdOrderByIdAsc(id).stream().map(Sheet::getId).toList();
    }

    /** The sheet's parent sheet id; null when none (or the sheet is unknown). */
    @Transactional(readOnly = true)
    public String parent(String id) {
        return sheets.findById(id).map(Sheet::getParentId).orElse(null);
    }

    /** The sheet the sheet was cloned from; null when it is not a clone (or the sheet is unknown). */
    @Transactional(readOnly = true)
    public String cloneSource(String id) {
        return sheets.findById(id).map(Sheet::getCloneSourceId).orElse(null);
    }

    /** Whether a sheet with this id exists (has been loaded). */
    @Transactional(readOnly = true)
    public boolean exists(String id) {
        return sheets.existsById(id);
    }

    /** Locks the sheet's row until the calling transaction ends; refuses an unknown sheet. */
    @Transactional
    public void lock(String id) {
        sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
    }

    /** Changes the sheet's today. */
    @Transactional
    public Sheet setToday(String id, LocalDate today) {
        Sheet sheet = sheets.findById(id).orElseThrow(() -> new SheetNotFoundException(id));
        if (sheet.isArchived()) {
            throw new SheetArchivedException(id);
        }
        sheet.setToday(today);
        return sheet;
    }

    /** Whether the sheet is archived; false for a sheet never loaded. */
    @Transactional(readOnly = true)
    public boolean archived(String id) {
        return sheets.findById(id).map(Sheet::isArchived).orElse(false);
    }

    /** Refuses a change on an archived sheet. */
    @Transactional(readOnly = true)
    public void requireNotArchived(String id) {
        if (archived(id)) {
            throw new SheetArchivedException(id);
        }
    }

    /** Archives the sheet (the caller checks who may). */
    @Transactional
    public Sheet archive(String id) {
        Sheet sheet = sheets.findForUpdate(id).orElseThrow(() -> new SheetNotFoundException(id));
        if (sheet.isArchived()) {
            throw new SheetArchivedException(id);
        }
        sheet.archive();
        return sheet;
    }
}
