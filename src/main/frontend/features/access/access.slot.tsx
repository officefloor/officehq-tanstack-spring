import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useSheetGrades } from '../grades/grades';
import { sheetKey } from '../session/session';
import { periodsKey } from '../periods/periods';
import { claimsKey } from '../claims/claims';
import { CAP, ENTRY_DATE, FISCAL_START_MONTH, FLOOR, FROM_DATE, GRACE_DAYS, ROUNDING, LATE_PCT, LIMIT, NUMBERING_FROM, PERM, PERM_ACTIONS, PROOF_KINDS, POLICY_DATE, TERMS, ROLES, DELEGATION_DATE, delegationsKey, useDelegations, rolesKey, settingsKey, sheetPath, useRoles, useSettings } from './access';
import type { DelegationLine, RoleAssignment, Settings } from './access';

/**
 * The sheet's settings: the clerk limit (the highest due a clerk may settle; blank: no limit) and
 * the floor (the least a claim's live due can be) and the terms (business days from a claim's date to its
 * due-by, skipping weekends and holidays) and the late percent (charged on an overdue claim's figure for every full 30 days
 * overdue) and the policy date (a claim dated before it rounds half up, on or after it half to
 * even; blank: the sheet's today). Saving saves each field typed in; with every field blank it
 * clears the clerk limit. The policy date is saved whenever its field was typed in, so typing it
 * blank clears it. The period numbering from-date (blank: off) is saved the same way: while it is
 * a date and the sheet's today is on or after it, a claim opened is numbered within its period.
 * Terms may also be set per grade; a grade without its own terms uses the sheet's terms. A claim's
 * due-by is fixed when it is created, so terms saved later move no existing due-by. The cap (the
 * most a person's due-total can be; blank: none) is saved whenever its field was typed in or
 * entered, so saving it blank clears it; a person's cap is the one in force on the date of their
 * latest claim that counts, and a claim's clerk limit the one in force on its own date.
 *
 * The policy settings (the rounding mode, the floor, the cap, the terms, the late percent and the
 * clerk limit) are versioned together: every change to one of them is a new policy version, numbered
 * from 1 in the order made; the current version number is shown.
 *
 * The clerk limit, the floor, the terms (the sheet's and each grade's), the late percent and the cap
 * are dated: each has a from-date field (blank: the sheet's today), and a save records the value from
 * that date, keeping the values recorded before (a save from a date already recorded replaces it).
 * The value shown in force is the one on the sheet's today.
 *
 * The proof threshold (blank: none) is dated the same way and saved whenever its field was typed in
 * or entered, so saving it blank clears it: a claim whose due is above the threshold in force on
 * its date is not settled or approved while it has no proof.
 *
 * The note threshold (blank: none) is dated and saved the same way: a claim whose due is above the
 * threshold in force on its date is not opened while its note is empty.
 *
 * The review threshold (blank: none) is dated and saved the same way: a claim whose due is above
 * the threshold in force on its date goes to REVIEW when opened, until a steward reviews it.
 *
 * The permission matrix says, for each of open, settle, void, reassign, close, reopen and today, which
 * roles may take it (a comma separated list; blank keeps the standing rule). It is not dated, and
 * an entry is saved whenever its field was typed in or entered, so saving it blank clears it.
 *
 * The grace days (a whole number; blank: off) are not dated and are saved whenever their field was
 * typed in or entered, so saving them blank turns them off: when the sheet's today is changed, every
 * open period whose to-date plus the grace days is before the new today is closed.
 *
 * Grace days may be set per grade (a whole number; blank: none), dated like the floor and saved
 * whenever the field was typed in, entered or given a from-date. A claim whose person's grade on its
 * date has grace days in force on that date is overdue only once its due-by plus the grace days is
 * before the sheet's today, and its late charge's 30-day boundaries count from there; its due-by
 * shown is unchanged.
 *
 * The proof threshold may be set per grade (0.00 or more; blank: none), dated like the floor and
 * saved whenever the field was typed in, entered or given a from-date. A claim whose person's grade
 * on its date has a threshold in force on that date uses it in place of the sheet's.
 *
 * The entry date (a date; blank: off) is not dated and is saved whenever its field was typed in or
 * entered, so saving it blank turns it off: while set, it is a new claim's default date in place of
 * the sheet's today (the claim form, the quick-add bar, a pasted line with a blank date, a correction).
 *
 * The alert threshold (0.00 or more; blank: off) is not dated and is saved whenever its field was
 * typed in or entered, so saving it blank turns it off: after a change's rollup, each person whose
 * due-total went from at or below it to above it writes ALERT.
 *
 * The proof kinds (a comma separated list of receipt and photo; blank: none) are not dated and are
 * saved whenever their field was typed in or entered, so saving it blank turns them off: while set,
 * a claim above the proof threshold needs at least one proof of each listed kind before it is
 * settled or approved.
 *
 * The parent sheet (a sheet id; blank: none) is not dated and is saved whenever its field was typed
 * in or entered: a grade with no rate in force on a date uses the parent's, then the parent's parent,
 * up to three levels up. The sheet itself, a sheet that has this sheet as an ancestor, or a sheet
 * never loaded is refused.
 */
function SheetSettings({ user, sheet }: { user: string; sheet: string }) {
  const grades = useSheetGrades(sheet);
  const settings = useSettings(sheet);
  const queryClient = useQueryClient();
  const [limit, setLimit] = useState('');
  const [floor, setFloor] = useState('');
  const [terms, setTerms] = useState('');
  const [gradeTerms, setGradeTerms] = useState<Record<string, string>>({});
  const [gradeGrace, setGradeGrace] = useState<Record<string, string>>({});
  const [gradeGraceTouched, setGradeGraceTouched] = useState<Record<string, boolean>>({});
  const [gradeLimit, setGradeLimit] = useState<Record<string, string>>({});
  const [gradeLimitTouched, setGradeLimitTouched] = useState<Record<string, boolean>>({});
  const [gradeProof, setGradeProof] = useState<Record<string, string>>({});
  const [gradeProofTouched, setGradeProofTouched] = useState<Record<string, boolean>>({});
  const [latePct, setLatePct] = useState('');
  const [policyDate, setPolicyDate] = useState('');
  const [policyTouched, setPolicyTouched] = useState(false);
  const [numberingFrom, setNumberingFrom] = useState('');
  const [numberingTouched, setNumberingTouched] = useState(false);
  const [cap, setCap] = useState('');
  const [capTouched, setCapTouched] = useState(false);
  const [proofThreshold, setProofThreshold] = useState('');
  const [proofTouched, setProofTouched] = useState(false);
  const [noteThreshold, setNoteThreshold] = useState('');
  const [noteTouched, setNoteTouched] = useState(false);
  const [reviewThreshold, setReviewThreshold] = useState('');
  const [reviewTouched, setReviewTouched] = useState(false);
  const [rounding, setRounding] = useState('');
  const [roundingTouched, setRoundingTouched] = useState(false);
  const [graceDays, setGraceDays] = useState('');
  const [graceTouched, setGraceTouched] = useState(false);
  const [escalateAfter, setEscalateAfter] = useState('');
  const [escalateTouched, setEscalateTouched] = useState(false);
  const [reviewSla, setReviewSla] = useState('');
  const [reviewSlaTouched, setReviewSlaTouched] = useState(false);
  const [pendingSla, setPendingSla] = useState('');
  const [pendingSlaTouched, setPendingSlaTouched] = useState(false);
  const [maxOpen, setMaxOpen] = useState('');
  const [maxOpenTouched, setMaxOpenTouched] = useState(false);
  const [scoreMid, setScoreMid] = useState('');
  const [scoreMidTouched, setScoreMidTouched] = useState(false);
  const [scoreHigh, setScoreHigh] = useState('');
  const [scoreHighTouched, setScoreHighTouched] = useState(false);
  const [scoreLog, setScoreLog] = useState('');
  const [scoreLogTouched, setScoreLogTouched] = useState(false);
  const [fiscalStartMonth, setFiscalStartMonth] = useState('');
  const [entryDate, setEntryDate] = useState('');
  const [entryTouched, setEntryTouched] = useState(false);
  const [pot, setPot] = useState('');
  const [potTouched, setPotTouched] = useState(false);
  const [alertThreshold, setAlertThreshold] = useState('');
  const [alertTouched, setAlertTouched] = useState(false);
  const [proofKinds, setProofKinds] = useState('');
  const [proofKindsTouched, setProofKindsTouched] = useState(false);
  const [defaultGrade, setDefaultGrade] = useState('');
  const [defaultGradeTouched, setDefaultGradeTouched] = useState(false);
  const [parent, setParent] = useState('');
  const [parentTouched, setParentTouched] = useState(false);
  const [from, setFrom] = useState<Record<string, string>>({});
  const [perms, setPerms] = useState<Record<string, string>>({});
  const [permTouched, setPermTouched] = useState<Record<string, boolean>>({});
  const [error, setError] = useState('');

  const fromOf = (key: string) => (from[key] ?? '').trim();

  /** Clears the form once a save is sent: what is typed while it runs is kept for the next save. */
  const reset = () => {
    setLimit('');
    setFloor('');
    setTerms('');
    setGradeTerms({});
    setGradeGrace({});
    setGradeGraceTouched({});
    setGradeLimit({});
    setGradeLimitTouched({});
    setGradeProof({});
    setGradeProofTouched({});
    setLatePct('');
    setPolicyDate('');
    setPolicyTouched(false);
    setNumberingFrom('');
    setNumberingTouched(false);
    setCap('');
    setCapTouched(false);
    setProofThreshold('');
    setProofTouched(false);
    setNoteThreshold('');
    setNoteTouched(false);
    setReviewThreshold('');
    setReviewTouched(false);
    setRounding('');
    setRoundingTouched(false);
    setGraceDays('');
    setGraceTouched(false);
    setEscalateAfter('');
    setEscalateTouched(false);
    setReviewSla('');
    setReviewSlaTouched(false);
    setPendingSla('');
    setPendingSlaTouched(false);
    setMaxOpen('');
    setMaxOpenTouched(false);
    setScoreMid('');
    setScoreMidTouched(false);
    setScoreHigh('');
    setScoreHighTouched(false);
    setScoreLog('');
    setScoreLogTouched(false);
    setFiscalStartMonth('');
    setEntryDate('');
    setEntryTouched(false);
    setPot('');
    setPotTouched(false);
    setAlertThreshold('');
    setAlertTouched(false);
    setProofKinds('');
    setProofKindsTouched(false);
    setDefaultGrade('');
    setDefaultGradeTouched(false);
    setParent('');
    setParentTouched(false);
    setFrom({});
    setPerms({});
    setPermTouched({});
  };

  /** The from-date field of a dated setting (blank: the sheet's today). */
  const fromField = (key: string) => (
    <label>
      from{' '}
      <input
        data-testid={`setting-${key}-from`}
        placeholder="yyyy-mm-dd (blank: today)"
        value={from[key] ?? ''}
        onChange={(e) => {
          const value = e.target.value;
          setFrom((was) => ({ ...was, [key]: value }));
          setError('');
        }}
      />
    </label>
  );

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: async (body: { from: Record<string, string>; limit: string | null; floor: string | null; terms: string | null; gradeTerms: [string, string][]; gradeGrace: [string, string][]; gradeProof: [string, string][]; gradeLimit: [string, string][]; latePct: string | null; policyDate: string | null; numberingFrom: string | null; cap: string | null; proofThreshold: string | null; noteThreshold: string | null; reviewThreshold: string | null; rounding: string | null; graceDays: string | null; escalateAfter: string | null; reviewSla: string | null; pendingSla: string | null; maxOpen: string | null; scoreMid: string | null; scoreHigh: string | null; scoreLog: string | null; fiscalStartMonth: string | null; entryDate: string | null; pot: string | null; alertThreshold: string | null; proofKinds: string | null; defaultGrade: string | null; parent: string | null; perms: [string, string][] }) => {
      let saved: Settings | undefined;
      if (body.limit !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/clerk-limit`, { user, value: body.limit, from: body.from['clerk-limit'] ?? '' });
      }
      for (const [grade, value] of body.gradeLimit) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/clerk-limit/${encodeURIComponent(grade)}`, {
          user,
          value,
          from: body.from[`clerk-limit-${grade}`] ?? '',
        });
      }
      if (body.floor !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/floor`, { user, value: body.floor, from: body.from['floor'] ?? '' });
      }
      if (body.terms !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/terms`, { user, value: body.terms, from: body.from['terms'] ?? '' });
      }
      for (const [grade, value] of body.gradeTerms) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/terms/${encodeURIComponent(grade)}`, {
          user,
          value,
          from: body.from[`terms-${grade}`] ?? '',
        });
      }
      for (const [grade, value] of body.gradeGrace) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/grace/${encodeURIComponent(grade)}`, {
          user,
          value,
          from: body.from[`grace-${grade}`] ?? '',
        });
      }
      for (const [grade, value] of body.gradeProof) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/proof-threshold/${encodeURIComponent(grade)}`, {
          user,
          value,
          from: body.from[`proof-threshold-${grade}`] ?? '',
        });
      }
      if (body.latePct !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/late-pct`, { user, value: body.latePct, from: body.from['late-pct'] ?? '' });
      }
      if (body.policyDate !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/policy-date`, { user, value: body.policyDate });
      }
      if (body.numberingFrom !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/period-numbering-from`, { user, value: body.numberingFrom });
      }
      if (body.cap !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/cap`, { user, value: body.cap, from: body.from['cap'] ?? '' });
      }
      if (body.proofThreshold !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/proof-threshold`, { user, value: body.proofThreshold, from: body.from['proof-threshold'] ?? '' });
      }
      if (body.noteThreshold !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/note-threshold`, { user, value: body.noteThreshold, from: body.from['note-threshold'] ?? '' });
      }
      if (body.reviewThreshold !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/review-threshold`, { user, value: body.reviewThreshold, from: body.from['review-threshold'] ?? '' });
      }
      if (body.rounding !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/rounding`, { user, value: body.rounding, from: body.from['rounding'] ?? '' });
      }
      if (body.graceDays !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/grace-days`, { user, value: body.graceDays });
      }
      if (body.escalateAfter !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/escalate-after`, { user, value: body.escalateAfter });
      }
      if (body.reviewSla !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/review-sla`, { user, value: body.reviewSla });
      }
      if (body.pendingSla !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/pending-sla`, { user, value: body.pendingSla });
      }
      if (body.maxOpen !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/max-open`, { user, value: body.maxOpen });
      }
      if (body.scoreMid !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/score-mid`, { user, value: body.scoreMid });
      }
      if (body.scoreHigh !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/score-high`, { user, value: body.scoreHigh });
      }
      if (body.scoreLog !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/score-log`, { user, value: body.scoreLog });
      }
      if (body.fiscalStartMonth !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/fiscal-start-month`, { user, value: body.fiscalStartMonth });
      }
      if (body.entryDate !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/entry-date`, { user, value: body.entryDate });
      }
      if (body.pot !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/pot`, { user, value: body.pot });
      }
      if (body.alertThreshold !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/alert-threshold`, { user, value: body.alertThreshold });
      }
      if (body.proofKinds !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/proof-kinds`, { user, value: body.proofKinds });
      }
      if (body.defaultGrade !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/default-grade`, { user, value: body.defaultGrade });
      }
      if (body.parent !== null) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/parent`, { user, value: body.parent });
      }
      for (const [action, value] of body.perms) {
        saved = await putJson<Settings>(`${sheetPath(sheet)}/settings/perm/${encodeURIComponent(action)}`, { user, value });
      }
      return {
        saved,
        figuresMoved: body.floor !== null || body.latePct !== null || body.policyDate !== null || body.cap !== null || body.rounding !== null
          || body.gradeGrace.length > 0 || body.pot !== null || body.parent !== null,
        fiscalMoved: body.fiscalStartMonth !== null,
        reviewSlaMoved: body.reviewSla !== null || body.pendingSla !== null,
      };
    },
    onSuccess: async ({ saved, figuresMoved, fiscalMoved, reviewSlaMoved }) => {
      if (saved) queryClient.setQueryData(settingsKey(sheet), saved);
      // The floor moves every live due and total (terms move nothing already created), and
      // the late percent every overdue claim's due, the policy date how every live due rounds,
      // so everything on the sheet is re-read.
      await queryClient.invalidateQueries({ queryKey: figuresMoved ? sheetKey(sheet) : settingsKey(sheet) });
      // The fiscal start month moves the fiscal year each period shows.
      if (fiscalMoved && !figuresMoved) await queryClient.invalidateQueries({ queryKey: periodsKey(sheet) });
      // The review SLA moves which REVIEW claims show late.
      if (reviewSlaMoved && !figuresMoved) await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
    onError: async () => {
      setError('That setting could not be saved.');
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    // A viewer changes nothing; the server decides, since a viewer acting under a delegation in
    // force on the sheet's today acts as a steward, and its refusal shows as this form's error.
    const l = limit.trim();
    const f = floor.trim();
    const t = terms.trim();
    const p = latePct.trim();
    const d = policyDate.trim();
    const n = numberingFrom.trim();
    const k = cap.trim();
    const q = proofThreshold.trim();
    const nt = noteThreshold.trim();
    const rt = reviewThreshold.trim();
    const rd = rounding.trim();
    const gd = graceDays.trim();
    const ea = escalateAfter.trim();
    const rs = reviewSla.trim();
    const ps = pendingSla.trim();
    const mo = maxOpen.trim();
    const sm = scoreMid.trim();
    const sh = scoreHigh.trim();
    const sl = scoreLog.trim();
    const fm = fiscalStartMonth.trim();
    const ed = entryDate.trim();
    const pt = pot.trim();
    const pa = parent.trim();
    const at = alertThreshold.trim();
    const dg = defaultGrade.trim();
    const pk = proofKinds.split(',').map((kind) => kind.trim()).filter((kind) => kind !== '').join(',');
    const g = grades.map((grade) => [grade, (gradeTerms[grade] ?? '').trim()] as [string, string]).filter(([, v]) => v !== '');
    if (dg !== '' && !grades.includes(dg)) {
      setError(`Type a default grade of ${grades.join(', ')}, or leave it blank for A.`);
      return;
    }
    if (!LIMIT.test(l)) {
      setError('Type a clerk limit of 0.00 or more, with up to two decimals, or leave it blank for no limit.');
      return;
    }
    if (f !== '' && !FLOOR.test(f)) {
      setError('Type a floor of 0.00 or more, with up to two decimals.');
      return;
    }
    if (t !== '' && !TERMS.test(t)) {
      setError('Type terms as a whole number of days.');
      return;
    }
    if (grades.some((grade) => !GRACE_DAYS.test((gradeGrace[grade] ?? '').trim()))) {
      setError('Type a grade\'s grace days as a whole number of days, or leave it blank for none.');
      return;
    }
    if (grades.some((grade) => !LIMIT.test((gradeLimit[grade] ?? '').trim()))) {
      setError('Type a grade\'s clerk limit of 0.00 or more, with up to two decimals, or leave it blank for the sheet\'s.');
      return;
    }
    if (grades.some((grade) => !CAP.test((gradeProof[grade] ?? '').trim()))) {
      setError('Type a grade\'s proof threshold of 0.00 or more, with up to two decimals, or leave it blank for none.');
      return;
    }
    if (g.some(([, v]) => !TERMS.test(v))) {
      setError('Type a grade\'s terms as a whole number of days.');
      return;
    }
    if (p !== '' && !LATE_PCT.test(p)) {
      setError('Type a late percent of 0.00 or more, with up to two decimals.');
      return;
    }
    if (!POLICY_DATE.test(d) || (d !== '' && Number.isNaN(Date.parse(d)))) {
      setError('Type a policy date as yyyy-mm-dd, or leave it blank for the sheet\'s today.');
      return;
    }
    if (!NUMBERING_FROM.test(n) || (n !== '' && Number.isNaN(Date.parse(n)))) {
      setError('Type a period numbering from-date as yyyy-mm-dd, or leave it blank for off.');
      return;
    }
    if (!CAP.test(k)) {
      setError('Type a cap of 0.00 or more, with up to two decimals, or leave it blank for no cap.');
      return;
    }
    if (!CAP.test(q)) {
      setError('Type a proof threshold of 0.00 or more, with up to two decimals, or leave it blank for none.');
      return;
    }
    if (!CAP.test(nt)) {
      setError('Type a note threshold of 0.00 or more, with up to two decimals, or leave it blank for none.');
      return;
    }
    if (!CAP.test(rt)) {
      setError('Type a review threshold of 0.00 or more, with up to two decimals, or leave it blank for none.');
      return;
    }
    if (!ROUNDING.test(rd)) {
      setError('Type a rounding mode of half-up or half-even, or leave it blank for none.');
      return;
    }
    if (!GRACE_DAYS.test(gd)) {
      setError('Type grace days as a whole number of days, or leave it blank for off.');
      return;
    }
    if (!GRACE_DAYS.test(ea)) {
      setError('Type the escalation gap as a whole number of days, or leave it blank for off.');
      return;
    }
    if (!GRACE_DAYS.test(mo)) {
      setError('Type the maximum of open claims as a whole number, or leave it blank for none.');
      return;
    }
    if (!GRACE_DAYS.test(rs)) {
      setError('Type the review SLA as a whole number of days, or leave it blank for none.');
      return;
    }
    if (fm !== '' && !FISCAL_START_MONTH.test(fm)) {
      setError('Type the fiscal year start month as a whole number from 1 to 12.');
      return;
    }
    if (!ENTRY_DATE.test(ed) || (ed !== '' && Number.isNaN(Date.parse(ed)))) {
      setError('Type an entry date as yyyy-mm-dd, or leave it blank for off.');
      return;
    }
    if (!CAP.test(pt)) {
      setError('Type a pot of 0.00 or more, with up to two decimals, or leave it blank for none.');
      return;
    }
    if (!CAP.test(at)) {
      setError('Type an alert threshold of 0.00 or more, with up to two decimals, or leave it blank for off.');
      return;
    }
    if (!PROOF_KINDS.test(pk)) {
      setError('Type the proof kinds as a comma separated list of receipt and photo, or leave it blank for none.');
      return;
    }
    const dated = ['clerk-limit', 'floor', 'terms', 'late-pct', 'cap', 'proof-threshold', 'note-threshold', 'review-threshold', 'rounding', ...grades.map((grade) => `terms-${grade}`), ...grades.map((grade) => `grace-${grade}`), ...grades.map((grade) => `proof-threshold-${grade}`), ...grades.map((grade) => `clerk-limit-${grade}`)];
    const froms: Record<string, string> = {};
    for (const key of dated) {
      const d = fromOf(key);
      if (d === '') continue;
      if (!FROM_DATE.test(d) || Number.isNaN(Date.parse(d))) {
        setError('Type a from-date as yyyy-mm-dd, or leave it blank for the sheet\'s today.');
        return;
      }
      froms[key] = d;
    }
    const needsValue: [string, string][] = [['floor', f], ['terms', t], ['late-pct', p],
      ...grades.map((grade) => [`terms-${grade}`, (gradeTerms[grade] ?? '').trim()] as [string, string])];
    if (needsValue.some(([key, v]) => froms[key] !== undefined && v === '')) {
      setError('Type the value to save from that date.');
      return;
    }
    const touchedPerms = PERM_ACTIONS.map(([action]) => action).filter((action) => permTouched[action]);
    const pm = touchedPerms.map((action) => [action, (perms[action] ?? '').trim()] as [string, string]);
    if (pm.some(([, v]) => !PERM.test(v))) {
      setError('Type the roles allowed as a comma separated list of clerk and steward, or leave it blank for the standing rule.');
      return;
    }
    const gg = grades.filter((grade) => gradeGraceTouched[grade] || (gradeGrace[grade] ?? '').trim() !== ''
      || froms[`grace-${grade}`] !== undefined).map((grade) => [grade, (gradeGrace[grade] ?? '').trim()] as [string, string]);
    const gp = grades.filter((grade) => gradeProofTouched[grade] || (gradeProof[grade] ?? '').trim() !== ''
      || froms[`proof-threshold-${grade}`] !== undefined).map((grade) => [grade, (gradeProof[grade] ?? '').trim()] as [string, string]);
    const gl = grades.filter((grade) => gradeLimitTouched[grade] || (gradeLimit[grade] ?? '').trim() !== ''
      || froms[`clerk-limit-${grade}`] !== undefined).map((grade) => [grade, (gradeLimit[grade] ?? '').trim()] as [string, string]);
    if (!once.take()) return;
    reset();
    save.mutate({
      perms: pm,
      from: froms,
      limit: l !== '' || froms['clerk-limit'] !== undefined
        || (f === '' && t === '' && g.length === 0 && p === '' && !policyTouched && !numberingTouched && !capTouched && froms['cap'] === undefined
          && !proofTouched && q === '' && froms['proof-threshold'] === undefined && pm.length === 0
          && !noteTouched && nt === '' && froms['note-threshold'] === undefined
          && !reviewTouched && rt === '' && froms['review-threshold'] === undefined
          && !roundingTouched && rd === '' && froms['rounding'] === undefined
          && !graceTouched && gd === '' && !escalateTouched && ea === '' && !reviewSlaTouched && rs === '' && !pendingSlaTouched && ps === '' && !maxOpenTouched && mo === '' && !scoreMidTouched && sm === '' && !scoreHighTouched && sh === '' && !scoreLogTouched && sl === '' && fm === '' && !entryTouched && ed === '' && !potTouched && pt === '' && !alertTouched && at === '' && !proofKindsTouched && pk === '' && !defaultGradeTouched && dg === '' && !parentTouched && pa === '' && gg.length === 0 && gp.length === 0 && gl.length === 0)
        ? l : null,
      cap: capTouched || k !== '' || froms['cap'] !== undefined ? k : null,
      proofThreshold: proofTouched || q !== '' || froms['proof-threshold'] !== undefined ? q : null,
      noteThreshold: noteTouched || nt !== '' || froms['note-threshold'] !== undefined ? nt : null,
      reviewThreshold: reviewTouched || rt !== '' || froms['review-threshold'] !== undefined ? rt : null,
      rounding: roundingTouched || rd !== '' || froms['rounding'] !== undefined ? rd : null,
      graceDays: graceTouched || gd !== '' ? gd : null,
      escalateAfter: escalateTouched || ea !== '' ? ea : null,
      reviewSla: reviewSlaTouched || rs !== '' ? rs : null,
      pendingSla: pendingSlaTouched || ps !== '' ? ps : null,
      maxOpen: maxOpenTouched || mo !== '' ? mo : null,
      scoreMid: scoreMidTouched || sm !== '' ? sm : null,
      scoreHigh: scoreHighTouched || sh !== '' ? sh : null,
      scoreLog: scoreLogTouched || sl !== '' ? sl : null,
      fiscalStartMonth: fm !== '' ? fm : null,
      entryDate: entryTouched || ed !== '' ? ed : null,
      pot: potTouched || pt !== '' ? pt : null,
      alertThreshold: alertTouched || at !== '' ? at : null,
      proofKinds: proofKindsTouched || pk !== '' ? pk : null,
      defaultGrade: defaultGradeTouched || dg !== '' ? dg : null,
      parent: parentTouched || pa !== '' ? pa : null,
      policyDate: policyTouched ? d : null,
      numberingFrom: numberingTouched ? n : null,
      floor: f !== '' ? f : null,
      terms: t !== '' ? t : null,
      gradeTerms: g,
      gradeGrace: gg,
      gradeProof: gp,
      gradeLimit: gl,
      latePct: p !== '' ? p : null,
    });
  };

  return (
    <section data-testid="settings-panel">
      <h2>Settings</h2>
      <form onSubmit={submit} data-testid="settings-form">
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            placeholder="0.00 (blank: no limit)"
            value={limit}
            onChange={(e) => {
              setLimit(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('clerk-limit')}{' '}
        {grades.map((grade) => (
          <span key={`clerk-limit-${grade}`}>
            <label>
              Clerk limit for grade {grade}{' '}
              <input
                data-testid={`setting-clerk-limit-${grade}`}
                placeholder="0.00 (blank: the sheet's)"
                value={gradeLimit[grade] ?? ''}
                onKeyDown={() => setGradeLimitTouched((was) => ({ ...was, [grade]: true }))}
                onChange={(e) => {
                  const value = e.target.value;
                  setGradeLimit((was) => ({ ...was, [grade]: value }));
                  setGradeLimitTouched((was) => ({ ...was, [grade]: true }));
                  setError('');
                }}
              />
            </label>{' '}
            {fromField(`clerk-limit-${grade}`)}{' '}
          </span>
        ))}
        <label>
          Floor{' '}
          <input
            data-testid="setting-floor"
            placeholder="1.00"
            value={floor}
            onChange={(e) => {
              setFloor(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('floor')}{' '}
        <label>
          Terms (days){' '}
          <input
            data-testid="setting-terms"
            placeholder="14"
            value={terms}
            onChange={(e) => {
              setTerms(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('terms')}{' '}
        {grades.map((grade) => (
          <span key={grade}>
            <label>
              Terms for grade {grade} (days){' '}
              <input
                data-testid={`setting-terms-${grade}`}
                placeholder="blank: the sheet's terms"
                value={gradeTerms[grade] ?? ''}
                onChange={(e) => {
                  const value = e.target.value;
                  setGradeTerms((was) => ({ ...was, [grade]: value }));
                  setError('');
                }}
              />
            </label>{' '}
            {fromField(`terms-${grade}`)}{' '}
          </span>
        ))}
        {grades.map((grade) => (
          <span key={`grace-${grade}`}>
            <label>
              Grace days for grade {grade}{' '}
              <input
                data-testid={`setting-grace-${grade}`}
                placeholder="blank: none"
                value={gradeGrace[grade] ?? ''}
                onKeyDown={() => setGradeGraceTouched((was) => ({ ...was, [grade]: true }))}
                onChange={(e) => {
                  const value = e.target.value;
                  setGradeGrace((was) => ({ ...was, [grade]: value }));
                  setGradeGraceTouched((was) => ({ ...was, [grade]: true }));
                  setError('');
                }}
              />
            </label>{' '}
            {fromField(`grace-${grade}`)}{' '}
          </span>
        ))}
        <label>
          Late percent{' '}
          <input
            data-testid="setting-late-pct"
            placeholder="0.00"
            value={latePct}
            onChange={(e) => {
              setLatePct(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('late-pct')}{' '}
        <label>
          Policy date{' '}
          <input
            data-testid="setting-policy-date"
            placeholder="yyyy-mm-dd (blank: today)"
            value={policyDate}
            onKeyDown={(e) => {
              // Deleting in an already blank field types it blank: that clears the policy date.
              if (e.key === 'Delete' || e.key === 'Backspace') setPolicyTouched(true);
            }}
            onChange={(e) => {
              setPolicyDate(e.target.value);
              setPolicyTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Period numbering from{' '}
          <input
            data-testid="setting-period-numbering-from"
            placeholder="yyyy-mm-dd (blank: off)"
            value={numberingFrom}
            onKeyDown={(e) => {
              // Deleting in an already blank field types it blank: that turns period numbering off.
              if (e.key === 'Delete' || e.key === 'Backspace') setNumberingTouched(true);
            }}
            onChange={(e) => {
              setNumberingFrom(e.target.value);
              setNumberingTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Cap{' '}
          <input
            data-testid="setting-cap"
            placeholder="0.00 (blank: no cap)"
            value={cap}
            onFocus={() => setCapTouched(true)}
            onChange={(e) => {
              setCap(e.target.value);
              setCapTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('cap')}{' '}
        <label>
          Proof threshold{' '}
          <input
            data-testid="setting-proof-threshold"
            placeholder="0.00 (blank: none)"
            value={proofThreshold}
            onFocus={() => setProofTouched(true)}
            onChange={(e) => {
              setProofThreshold(e.target.value);
              setProofTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('proof-threshold')}{' '}
        {grades.map((grade) => (
          <span key={`proof-threshold-${grade}`}>
            <label>
              Proof threshold for grade {grade}{' '}
              <input
                data-testid={`setting-proof-threshold-${grade}`}
                placeholder="0.00 (blank: the sheet's)"
                value={gradeProof[grade] ?? ''}
                onKeyDown={() => setGradeProofTouched((was) => ({ ...was, [grade]: true }))}
                onChange={(e) => {
                  const value = e.target.value;
                  setGradeProof((was) => ({ ...was, [grade]: value }));
                  setGradeProofTouched((was) => ({ ...was, [grade]: true }));
                  setError('');
                }}
              />
            </label>{' '}
            {fromField(`proof-threshold-${grade}`)}{' '}
          </span>
        ))}
        <label>
          Note threshold{' '}
          <input
            data-testid="setting-note-threshold"
            placeholder="0.00 (blank: none)"
            value={noteThreshold}
            onFocus={() => setNoteTouched(true)}
            onChange={(e) => {
              setNoteThreshold(e.target.value);
              setNoteTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('note-threshold')}{' '}
        <label>
          Review threshold{' '}
          <input
            data-testid="setting-review-threshold"
            placeholder="0.00 (blank: none)"
            value={reviewThreshold}
            onFocus={() => setReviewTouched(true)}
            onChange={(e) => {
              setReviewThreshold(e.target.value);
              setReviewTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('review-threshold')}{' '}
        <label>
          Rounding{' '}
          <input
            data-testid="setting-rounding"
            placeholder="half-up or half-even (blank: none)"
            value={rounding}
            onFocus={() => setRoundingTouched(true)}
            onChange={(e) => {
              setRounding(e.target.value);
              setRoundingTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        {fromField('rounding')}{' '}
        <label>
          Grace days{' '}
          <input
            data-testid="setting-grace-days"
            placeholder="days (blank: off)"
            value={graceDays}
            onFocus={() => setGraceTouched(true)}
            onChange={(e) => {
              setGraceDays(e.target.value);
              setGraceTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Escalate after{' '}
          <input
            data-testid="setting-escalate-after"
            placeholder="days (blank: off)"
            value={escalateAfter}
            onFocus={() => setEscalateTouched(true)}
            onChange={(e) => {
              setEscalateAfter(e.target.value);
              setEscalateTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Review SLA{' '}
          <input
            data-testid="setting-review-sla"
            placeholder="days (blank: none)"
            value={reviewSla}
            onFocus={() => setReviewSlaTouched(true)}
            onChange={(e) => {
              setReviewSla(e.target.value);
              setReviewSlaTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Pending SLA{' '}
          <input
            data-testid="setting-pending-sla"
            placeholder="days (blank: none)"
            value={pendingSla}
            onFocus={() => setPendingSlaTouched(true)}
            onChange={(e) => {
              setPendingSla(e.target.value);
              setPendingSlaTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Max open claims per person{' '}
          <input
            data-testid="setting-max-open"
            placeholder="whole number (blank: none)"
            value={maxOpen}
            onFocus={() => setMaxOpenTouched(true)}
            onChange={(e) => {
              setMaxOpen(e.target.value);
              setMaxOpenTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Score MID from{' '}
          <input
            data-testid="setting-score-mid"
            placeholder="whole number (blank: unset)"
            value={scoreMid}
            onFocus={() => setScoreMidTouched(true)}
            onChange={(e) => {
              setScoreMid(e.target.value);
              setScoreMidTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Score HIGH from{' '}
          <input
            data-testid="setting-score-high"
            placeholder="whole number (blank: unset)"
            value={scoreHigh}
            onFocus={() => setScoreHighTouched(true)}
            onChange={(e) => {
              setScoreHigh(e.target.value);
              setScoreHighTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Score log{' '}
          <input
            data-testid="setting-score-log"
            placeholder="on (blank: off)"
            value={scoreLog}
            onFocus={() => setScoreLogTouched(true)}
            onChange={(e) => {
              setScoreLog(e.target.value);
              setScoreLogTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Fiscal year start month{' '}
          <input
            data-testid="setting-fiscal-start-month"
            placeholder="1 to 12"
            value={fiscalStartMonth}
            onChange={(e) => {
              setFiscalStartMonth(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Entry date{' '}
          <input
            data-testid="setting-entry-date"
            placeholder="yyyy-mm-dd (blank: off)"
            value={entryDate}
            onFocus={() => setEntryTouched(true)}
            onChange={(e) => {
              setEntryDate(e.target.value);
              setEntryTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Pot{' '}
          <input
            data-testid="setting-pot"
            placeholder="amount (blank: none)"
            value={pot}
            onFocus={() => setPotTouched(true)}
            onChange={(e) => {
              setPot(e.target.value);
              setPotTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Alert threshold{' '}
          <input
            data-testid="setting-alert-threshold"
            placeholder="amount (blank: off)"
            value={alertThreshold}
            onFocus={() => setAlertTouched(true)}
            onChange={(e) => {
              setAlertThreshold(e.target.value);
              setAlertTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Proof kinds{' '}
          <input
            data-testid="setting-proof-kinds"
            placeholder="receipt,photo (blank: none)"
            value={proofKinds}
            onFocus={() => setProofKindsTouched(true)}
            onChange={(e) => {
              setProofKinds(e.target.value);
              setProofKindsTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Default grade{' '}
          <input
            data-testid="setting-default-grade"
            placeholder="A, B or C (blank: A)"
            value={defaultGrade}
            onFocus={() => setDefaultGradeTouched(true)}
            onChange={(e) => {
              setDefaultGrade(e.target.value);
              setDefaultGradeTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Parent sheet{' '}
          <input
            data-testid="setting-parent"
            placeholder="sheet id (blank: none)"
            value={parent}
            onFocus={() => setParentTouched(true)}
            onChange={(e) => {
              setParent(e.target.value);
              setParentTouched(true);
              setError('');
            }}
          />
        </label>{' '}
        {PERM_ACTIONS.map(([action, standing]) => (
          <span key={action}>
            <label>
              Who may {action}{' '}
              <input
                data-testid={`setting-perm-${action}`}
                placeholder={`roles (blank: ${standing})`}
                value={perms[action] ?? ''}
                onFocus={() => setPermTouched((was) => ({ ...was, [action]: true }))}
                onChange={(e) => {
                  const value = e.target.value;
                  setPerms((was) => ({ ...was, [action]: value }));
                  setPermTouched((was) => ({ ...was, [action]: true }));
                  setError('');
                }}
              />
            </label>{' '}
          </span>
        ))}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {error && (
          <p role="alert" data-testid="settings-error">
            {error}
          </p>
        )}
      </form>
      {settings.isError && <p role="alert">The settings could not be loaded.</p>}
      <p>
        Clerk limit in force:{' '}
        <span data-testid="setting-clerk-limit-current">
          {/* Blank while a save runs, so the value shown is always the one the store answered. */}
          {save.isPending ? '' : (settings.data?.clerkLimit ?? '')}
        </span>
      </p>
      {grades.map((grade) => (
        <p key={`clerk-limit-${grade}`}>
          Clerk limit in force for grade {grade}:{' '}
          <span data-testid={`setting-clerk-limit-${grade}-current`}>
            {save.isPending ? '' : (settings.data?.gradeClerkLimit?.[grade] ?? '')}
          </span>
        </p>
      ))}
      <p>
        Floor in force:{' '}
        <span data-testid="setting-floor-current">{save.isPending ? '' : (settings.data?.floor ?? '')}</span>
      </p>
      <p>
        Terms in force (days):{' '}
        <span data-testid="setting-terms-current">{save.isPending ? '' : (settings.data?.terms ?? '')}</span>
      </p>
      {grades.map((grade) => (
        <p key={grade}>
          Terms in force for grade {grade} (days):{' '}
          <span data-testid={`setting-terms-${grade}-current`}>
            {save.isPending ? '' : (settings.data?.gradeTerms?.[grade] ?? '')}
          </span>
        </p>
      ))}
      {grades.map((grade) => (
        <p key={`grace-${grade}`}>
          Grace days in force for grade {grade}:{' '}
          <span data-testid={`setting-grace-${grade}-current`}>
            {save.isPending ? '' : (settings.data?.gradeGrace?.[grade] ?? '')}
          </span>
        </p>
      ))}
      <p>
        Policy version:{' '}
        <span data-testid="policy-version">{save.isPending ? '' : (settings.data?.policyVersion ?? '')}</span>
      </p>
      <p>
        Cap in force:{' '}
        <span data-testid="setting-cap-current">{save.isPending ? '' : (settings.data?.cap ?? '')}</span>
      </p>
      <p>
        Proof threshold in force:{' '}
        <span data-testid="setting-proof-threshold-current">
          {save.isPending ? '' : (settings.data?.proofThreshold ?? '')}
        </span>
      </p>
      {grades.map((grade) => (
        <p key={`proof-threshold-${grade}`}>
          Proof threshold in force for grade {grade}:{' '}
          <span data-testid={`setting-proof-threshold-${grade}-current`}>
            {save.isPending ? '' : (settings.data?.gradeProofThreshold?.[grade] ?? '')}
          </span>
        </p>
      ))}
      <p>
        Note threshold in force:{' '}
        <span data-testid="setting-note-threshold-current">
          {save.isPending ? '' : (settings.data?.noteThreshold ?? '')}
        </span>
      </p>
      <p>
        Review threshold in force:{' '}
        <span data-testid="setting-review-threshold-current">
          {save.isPending ? '' : (settings.data?.reviewThreshold ?? '')}
        </span>
      </p>
      <p>
        Rounding in force:{' '}
        <span data-testid="setting-rounding-current">{save.isPending ? '' : (settings.data?.rounding ?? '')}</span>
      </p>
      <p>
        Late percent in force:{' '}
        <span data-testid="setting-late-pct-current">{save.isPending ? '' : (settings.data?.latePct ?? '')}</span>
      </p>
      <p>
        Policy date in force (blank: the sheet's today):{' '}
        <span data-testid="setting-policy-date-current">
          {save.isPending ? '' : (settings.data?.policyDate ?? '')}
        </span>
      </p>
      {PERM_ACTIONS.map(([action, standing]) => (
        <p key={action}>
          Roles who may {action} (blank: {standing}):{' '}
          <span data-testid={`setting-perm-${action}-current`}>
            {save.isPending ? '' : (settings.data?.permissions?.[action] ?? '')}
          </span>
        </p>
      ))}
      <p>
        Grace days (blank: off):{' '}
        <span data-testid="setting-grace-days-current">{save.isPending ? '' : (settings.data?.graceDays ?? '')}</span>
      </p>
      <p>
        Escalate after, days (blank: off):{' '}
        <span data-testid="setting-escalate-after-current">{save.isPending ? '' : (settings.data?.escalateAfter ?? '')}</span>
      </p>
      <p>
        Review SLA, days (blank: none):{' '}
        <span data-testid="setting-review-sla-current">{save.isPending ? '' : (settings.data?.reviewSla ?? '')}</span>
      </p>
      <p>
        Pending SLA, days (blank: none):{' '}
        <span data-testid="setting-pending-sla-current">{save.isPending ? '' : (settings.data?.pendingSla ?? '')}</span>
      </p>
      <p>
        Max open claims per person (blank: none):{' '}
        <span data-testid="setting-max-open-current">{save.isPending ? '' : (settings.data?.maxOpen ?? '')}</span>
      </p>
      <p>
        Score MID threshold (blank: unset):{' '}
        <span data-testid="setting-score-mid-current">{save.isPending ? '' : (settings.data?.scoreMid ?? '')}</span>
      </p>
      <p>
        Score HIGH threshold (blank: unset):{' '}
        <span data-testid="setting-score-high-current">{save.isPending ? '' : (settings.data?.scoreHigh ?? '')}</span>
      </p>
      <p>
        Score log (on, blank: off):{' '}
        <span data-testid="setting-score-log-current">{save.isPending ? '' : (settings.data?.scoreLog ?? '')}</span>
      </p>
      <p>
        Fiscal year start month:{' '}
        <span data-testid="setting-fiscal-start-month-current">
          {save.isPending ? '' : (settings.data?.fiscalStartMonth ?? '')}
        </span>
      </p>
      <p>
        Entry date (blank: off):{' '}
        <span data-testid="setting-entry-date-current">{save.isPending ? '' : (settings.data?.entryDate ?? '')}</span>
      </p>
      <p>
        Pot (blank: none):{' '}
        <span data-testid="setting-pot-current">{save.isPending ? '' : (settings.data?.pot ?? '')}</span>
      </p>
      <p>
        Alert threshold (blank: off):{' '}
        <span data-testid="setting-alert-threshold-current">{save.isPending ? '' : (settings.data?.alertThreshold ?? '')}</span>
      </p>
      <p>
        Proof kinds (blank: none):{' '}
        <span data-testid="setting-proof-kinds-current">{save.isPending ? '' : (settings.data?.proofKinds ?? '')}</span>
      </p>
      <p>
        Default grade (blank: A):{' '}
        <span data-testid="setting-default-grade-current">{save.isPending ? '' : (settings.data?.defaultGrade ?? '')}</span>
      </p>
      <p>
        Parent sheet (blank: none):{' '}
        <span data-testid="setting-parent-current">{save.isPending ? '' : (settings.data?.parent ?? '')}</span>
      </p>
      <p>
        Period numbering from (blank: off):{' '}
        <span data-testid="setting-period-numbering-from-current">
          {save.isPending ? '' : (settings.data?.periodNumberingFrom ?? '')}
        </span>
      </p>
    </section>
  );
}

/** The roles assigned on the sheet (any other name is a clerk), and a form to assign one. */
function Roles({ user, sheet }: { user: string; sheet: string }) {
  const roles = useRoles(sheet);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [role, setRole] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (body: { name: string; role: string }) =>
      putJson<RoleAssignment>(`${sheetPath(sheet)}/roles/${encodeURIComponent(body.name)}`, {
        user,
        role: body.role,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheet) });
      setName('');
      setRole('');
    },
    onError: () => setError('That role could not be set.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    const r = role.trim();
    if (n === '') {
      setError('Type a user name.');
      return;
    }
    if (!(ROLES as readonly string[]).includes(r)) {
      setError('Type a role: clerk, steward, viewer or restricted.');
      return;
    }
    if (!once.take()) return;
    save.mutate({ name: n, role: r });
  };

  return (
    <section data-testid="roles-panel">
      <h2>Roles</h2>
      <form onSubmit={submit} data-testid="role-form">
        <label>
          User{' '}
          <input
            data-testid="role-form-user"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Role{' '}
          <input
            data-testid="role-form-role"
            placeholder="clerk, steward, viewer or restricted"
            list="role-options"
            value={role}
            onChange={(e) => {
              setRole(e.target.value);
              setError('');
            }}
          />
          <datalist id="role-options">
            {ROLES.map((r) => (
              <option key={r} value={r} />
            ))}
          </datalist>
        </label>{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {error && (
          <p role="alert" data-testid="role-form-error">
            {error}
          </p>
        )}
      </form>
      {roles.isError && <p role="alert">The roles could not be loaded.</p>}
      <p>Any name not listed is a clerk.</p>
      <table data-testid="role-list">
        <thead>
          <tr>
            <th>User</th>
            <th>Role</th>
          </tr>
        </thead>
        <tbody>
          {(roles.data ?? []).map((r) => (
            <tr key={r.user} data-testid={`role-row-${r.user}`}>
              <td data-testid="role-user">{r.user}</td>
              <td data-testid="role-value">{r.role}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/**
 * The delegations of the steward role, and a form for a steward to delegate it to a user for a
 * from-date (blank: the sheet's today) to a to-date (blank: the from-date), inclusive. While the
 * sheet's today is inside the range the user acts as a steward in every rule. Anyone but a steward,
 * or a to-date before the from-date, is refused.
 */
function Delegations({ user, sheet }: { user: string; sheet: string }) {
  const delegations = useDelegations(sheet);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (body: { delegate: string; from: string; to: string }) =>
      postJson<DelegationLine>(`${sheetPath(sheet)}/delegations`, { user, ...body }),
    onSuccess: async () => {
      setName('');
      setFrom('');
      setTo('');
      // Who acts as a steward may have changed: everything on the sheet is re-read.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: async () => {
      setError('That delegation could not be made.');
      await queryClient.invalidateQueries({ queryKey: delegationsKey(sheet) });
    },
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    const f = from.trim();
    const t = to.trim();
    if (n === '') {
      setError('Type a user name.');
      return;
    }
    if (!DELEGATION_DATE.test(f) || !DELEGATION_DATE.test(t)) {
      setError('Type dates as yyyy-mm-dd.');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError('The to-date may not be before the from-date.');
      return;
    }
    if (!once.take()) return;
    save.mutate({ delegate: n, from: f, to: t });
  };

  const field = (testid: string, label: string, value: string, set: (v: string) => void, placeholder?: string) => (
    <label>
      {label}{' '}
      <input
        data-testid={testid}
        placeholder={placeholder}
        value={value}
        onChange={(e) => {
          set(e.target.value);
          setError('');
        }}
      />
    </label>
  );

  return (
    <section data-testid="delegate-panel">
      <h2>Delegations</h2>
      <form onSubmit={submit} data-testid="delegate-form">
        {field('delegate-user', 'User', name, setName)}{' '}
        {field('delegate-from', 'From', from, setFrom, 'yyyy-mm-dd (blank: today)')}{' '}
        {field('delegate-to', 'To', to, setTo, 'yyyy-mm-dd (blank: the from-date)')}{' '}
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate steward role
        </button>
        {error && (
          <p role="alert" data-testid="delegate-error">
            {error}
          </p>
        )}
      </form>
      {delegations.isError && <p role="alert">The delegations could not be loaded.</p>}
      <ul data-testid="delegate-list">
        {(delegations.data ?? []).map((d) => (
          <li key={d.id} data-testid="delegate-line">
            <span data-testid="delegate-line-user">{d.user}</span> acts as a steward for{' '}
            <span data-testid="delegate-line-delegator">{d.delegator}</span> from{' '}
            <span data-testid="delegate-line-from">{d.from}</span> to{' '}
            <span data-testid="delegate-line-to">{d.to}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contributions = [
  SheetPanels.fill({ order: 8, Component: SheetSettings }),
  SheetPanels.fill({ order: 9, Component: Roles }),
  SheetPanels.fill({ order: 9.5, Component: Delegations }),
];
