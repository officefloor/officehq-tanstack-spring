import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { peopleShownKey } from '../crews/crewsQuery';
import { ALERT_THRESHOLD, CAP, DATED_KEYS, DEFAULT_GRADE, FISCAL_START_MONTH, FLOOR, GRACE_DAYS, SCORE_THRESHOLD, GRADES, LATE_PCT, LIMIT, NOTE_THRESHOLD, PERM_ACTIONS, PERM_ROLES, PERM_ROLE_NAMES, PERM_STANDING, POLICY_DATE, PARENT, POT, PROOF_KINDS, PROOF_THRESHOLD, ROLES, ROUNDING, TERMS, rolesKey, saveSettings, setRole, settingsKey, useRoles, useSettings } from './settingsQuery';
import { poolsKey } from '../pools/poolsQuery';
import type { DatedKey, Grade, PermAction, SettingsChange } from './settingsQuery';

// The sheet's settings: the clerk limit (the largest due a clerk may settle), the floor (a claim's
// live due is at least this), the terms (a claim is due this many business days after its date; a grade may
// have its own, and a claim's due-by is fixed when it is created), the late percent (an
// overdue claim's due gains this percent of its figure per full 30 days overdue), and the role each
// user name holds — clerk (the default for any name), steward (settles anything) or viewer (sees
// everything, changes nothing). The policy date
// decides how a claim's live figures round: half up when dated before it, half to even on or after
// it (blank: the sheet's today). From the period numbering date (blank: off), a claim opened is
// numbered within its period (<period>-<n>), or X-<n> when in no period. The cap (blank: none)
// is the most a person's due-total can be; what their figures add up to above it is their excess.
// A claim whose due is above the proof threshold in force on its date (blank: none) cannot be
// settled or approved while it has no proof; a grade's own proof threshold (blank: none), in force on
// the claim's date for its person's grade then, takes the sheet's place when one is set. A claim whose due is above the note threshold in force
// on its date (blank: none) cannot be opened while its note is empty. The permission matrix gives, for each of open, settle,
// void, reassign, close, reopen and today, the roles that may do it (blank: the standing rule); it is not
// dated. The entry date (blank: off) is the date a new claim with no date given takes in place of the
// sheet's today; it is not dated. The pot (blank: none) is shared out among the members of each
// balanced pool as their cuts; it is not dated. The parent (blank: none) is the sheet whose rates
// this one falls back to when a grade has no rate of its own on a date (then its parent's, up to
// three sheets up); it is not dated. The fiscal year start month (1 to 12, 1 unless set) is the
// month each fiscal year starts in; it is not dated. The alert threshold (blank: off) writes an ALERT
// audit line when a person's due-total rises above it; it is not dated. The proof kinds (a comma
// separated list of receipt and photo; blank: none) are the kinds a claim above the proof threshold
// needs at least one proof of each before it can be settled or approved; they are not dated.
// The settings that carry a figure (all but the policy date and the period numbering date) are
// dated: each is saved from a from-date (blank: the sheet's today), and the panel shows the value
// in force on the sheet's today.
function SettingsPanel() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const settings = useSettings(sheetId, user, sheet.isSuccess);
  const roles = useRoles(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <SettingsForm sheetId={sheetId} user={user} />
      <p>
        Policy version:{' '}
        <span data-testid="policy-version">{settings.data?.policyVersion ?? ''}</span>
      </p>
      <p>
        Clerk limit in force:{' '}
        <span data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</span>
        {settings.data && settings.data.clerkLimit === null && ' (none)'}
      </p>
      {GRADES.map((g) => (
        <p key={`clerk-limit-${g}`}>
          Clerk limit in force for grade {g}:{' '}
          <span data-testid={`setting-clerk-limit-${g}-current`}>{settings.data?.gradeClerkLimit?.[g] ?? ''}</span>
          {settings.data && (settings.data.gradeClerkLimit?.[g] ?? null) === null && " (none: the sheet's)"}
        </p>
      ))}
      <p>
        Floor in force: <span data-testid="setting-floor-current">{settings.data?.floor ?? ''}</span>
      </p>
      <p>
        Terms in force (days): <span data-testid="setting-terms-current">{settings.data?.terms ?? ''}</span>
      </p>
      {GRADES.map((g) => (
        <p key={g}>
          Terms in force for grade {g} (days):{' '}
          <span data-testid={`setting-terms-${g}-current`}>{settings.data?.gradeTerms?.[g] ?? ''}</span>
        </p>
      ))}
      <p>
        Late percent in force: <span data-testid="setting-late-pct-current">{settings.data?.latePct ?? ''}</span>
      </p>
      <p>
        Policy date in force:{' '}
        <span data-testid="setting-policy-date-current">{settings.data?.policyDate ?? ''}</span>
        {settings.data && settings.data.policyDate === null && " (the sheet's today)"}
      </p>
      <p>
        Period numbering from:{' '}
        <span data-testid="setting-period-numbering-from-current">{settings.data?.periodNumberingFrom ?? ''}</span>
        {settings.data && settings.data.periodNumberingFrom === null && ' (off)'}
      </p>
      <p>
        Cap in force: <span data-testid="setting-cap-current">{settings.data?.cap ?? ''}</span>
        {settings.data && settings.data.cap === null && ' (none)'}
      </p>
      <p>
        Proof threshold in force:{' '}
        <span data-testid="setting-proof-threshold-current">{settings.data?.proofThreshold ?? ''}</span>
        {settings.data && (settings.data.proofThreshold ?? null) === null && ' (none)'}
      </p>
      {GRADES.map((g) => (
        <p key={`proof-threshold-${g}`}>
          Proof threshold in force for grade {g}:{' '}
          <span data-testid={`setting-proof-threshold-${g}-current`}>{settings.data?.gradeProofThreshold?.[g] ?? ''}</span>
          {settings.data && (settings.data.gradeProofThreshold?.[g] ?? null) === null && " (none: the sheet's)"}
        </p>
      ))}
      <p>
        Note threshold in force:{' '}
        <span data-testid="setting-note-threshold-current">{settings.data?.noteThreshold ?? ''}</span>
        {settings.data && (settings.data.noteThreshold ?? null) === null && ' (none)'}
      </p>
      <p>
        Review threshold in force:{' '}
        <span data-testid="setting-review-threshold-current">{settings.data?.reviewThreshold ?? ''}</span>
        {settings.data && (settings.data.reviewThreshold ?? null) === null && ' (none)'}
      </p>
      <p>
        Grace days:{' '}
        <span data-testid="setting-grace-days-current">{settings.data?.graceDays ?? ''}</span>
        {settings.data && (settings.data.graceDays ?? null) === null && ' (off)'}
      </p>
      <p>
        Escalate after (days):{' '}
        <span data-testid="setting-escalate-after-current">{settings.data?.escalateAfter ?? ''}</span>
        {settings.data && (settings.data.escalateAfter ?? null) === null && ' (off)'}
      </p>
      <p>
        Review SLA (days):{' '}
        <span data-testid="setting-review-sla-current">{settings.data?.reviewSla ?? ''}</span>
        {settings.data && (settings.data.reviewSla ?? null) === null && ' (none)'}
      </p>
      <p>
        Pending SLA (days):{' '}
        <span data-testid="setting-pending-sla-current">{settings.data?.pendingSla ?? ''}</span>
        {settings.data && (settings.data.pendingSla ?? null) === null && ' (none)'}
      </p>
      <p>
        Max open claims per person:{' '}
        <span data-testid="setting-max-open-current">{settings.data?.maxOpen ?? ''}</span>
        {settings.data && (settings.data.maxOpen ?? null) === null && ' (none)'}
      </p>
      <p>
        Score thresholds: mid{' '}
        <span data-testid="setting-score-mid-current">{settings.data?.scoreMid ?? ''}</span>
        {settings.data && (settings.data.scoreMid ?? null) === null && ' (blank)'}, high{' '}
        <span data-testid="setting-score-high-current">{settings.data?.scoreHigh ?? ''}</span>
        {settings.data && (settings.data.scoreHigh ?? null) === null && ' (blank)'}
      </p>
      <p>
        Score log:{' '}
        <span data-testid="setting-score-log-current">{settings.data?.scoreLog ?? ''}</span>
        {settings.data && (settings.data.scoreLog ?? null) === null && ' (off)'}
      </p>
      {GRADES.map((g) => (
        <p key={`grace-${g}`}>
          Grace days in force for grade {g}:{' '}
          <span data-testid={`setting-grace-${g}-current`}>{settings.data?.gradeGrace?.[g] ?? ''}</span>
          {settings.data && (settings.data.gradeGrace?.[g] ?? null) === null && ' (none)'}
        </p>
      ))}
      <p>
        Entry date:{' '}
        <span data-testid="setting-entry-date-current">{settings.data?.entryDate ?? ''}</span>
        {settings.data && (settings.data.entryDate ?? null) === null && " (off: the sheet's today)"}
      </p>
      <p>
        Pot: <span data-testid="setting-pot-current">{settings.data?.pot ?? ''}</span>
        {settings.data && (settings.data.pot ?? null) === null && ' (none)'}
      </p>
      <p>
        Proof kinds: <span data-testid="setting-proof-kinds-current">{settings.data?.proofKinds ?? ''}</span>
        {settings.data && (settings.data.proofKinds ?? null) === null && ' (none)'}
      </p>
      <p>
        Default grade: <span data-testid="setting-default-grade-current">{settings.data?.defaultGrade ?? ''}</span>
        {settings.data && (settings.data.defaultGrade ?? null) === null && ' (none: A)'}
      </p>
      <p>
        Alert threshold: <span data-testid="setting-alert-threshold-current">{settings.data?.alertThreshold ?? ''}</span>
        {settings.data && (settings.data.alertThreshold ?? null) === null && ' (off)'}
      </p>
      <p>
        Rounding mode: <span data-testid="setting-rounding-current">{settings.data?.rounding ?? ''}</span>
        {settings.data && (settings.data.rounding ?? null) === null && ' (none: by the policy date)'}
      </p>
      <p>
        Parent sheet: <span data-testid="setting-parent-current">{settings.data?.parent ?? ''}</span>
        {settings.data && (settings.data.parent ?? null) === null && ' (none)'}
      </p>
      <p>
        Fiscal year starts in month:{' '}
        <span data-testid="setting-fiscal-start-month-current">{settings.data ? (settings.data.fiscalStartMonth ?? 1) : ''}</span>
      </p>
      <h3>Permissions</h3>
      <ul>
        {PERM_ACTIONS.map((a) => (
          <li key={a}>
            {a}: <span data-testid={`setting-perm-${a}-current`}>{settings.data?.permissions?.[a] ?? ''}</span>
            {settings.data && (settings.data.permissions?.[a] ?? '') === '' && ` (standing rule: ${PERM_STANDING[a]})`}
          </li>
        ))}
      </ul>
      {settings.isError && <p role="alert">The settings could not be loaded.</p>}
      <h3>Roles</h3>
      <RoleForm sheetId={sheetId} user={user} />
      {roles.isError && <p role="alert">The roles could not be loaded.</p>}
      <ul>
        {(roles.data ?? []).map((r) => (
          <li key={r.user} data-testid={`role-row-${r.user}`}>
            <span data-testid="role-user">{r.user}</span>: <span data-testid="role-value">{r.role}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

// The settings form: the clerk limit, the floor, the terms, the late percent, the policy date and the period numbering from-date (blank: off). Only a field touched since the last save is
// saved — one left alone keeps its value; a touched, blank clerk limit means no limit; a touched, blank policy date means the sheet's today.
type Touched = { limit: boolean; floor: boolean; terms: boolean; latePct: boolean; policyDate: boolean; periodNumberingFrom: boolean; cap: boolean; proofThreshold: boolean; graceDays: boolean; escalateAfter: boolean; reviewSla: boolean; pendingSla: boolean; maxOpen: boolean; scoreMid: boolean; scoreHigh: boolean; scoreLog: boolean; noteThreshold: boolean; reviewThreshold: boolean; entryDate: boolean; pot: boolean; parent: boolean; fiscalStartMonth: boolean; alertThreshold: boolean; rounding: boolean; proofKinds: boolean; defaultGrade: boolean };

const UNTOUCHED: Touched = { limit: false, floor: false, terms: false, latePct: false, policyDate: false, periodNumberingFrom: false, cap: false, proofThreshold: false, graceDays: false, escalateAfter: false, reviewSla: false, pendingSla: false, maxOpen: false, scoreMid: false, scoreHigh: false, scoreLog: false, noteThreshold: false, reviewThreshold: false, entryDate: false, pot: false, parent: false, fiscalStartMonth: false, alertThreshold: false, rounding: false, proofKinds: false, defaultGrade: false };

function SettingsForm({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [limit, setLimit] = useState('');
  const [floor, setFloor] = useState('');
  const [terms, setTerms] = useState('');
  const [gradeTerms, setGradeTerms] = useState<Partial<Record<Grade, string>>>({});
  // A grade's grace days touched since the last save are saved, blank meaning none.
  const [gradeGrace, setGradeGrace] = useState<Partial<Record<Grade, string>>>({});
  // A grade's proof threshold touched since the last save is saved, blank meaning none (the sheet's applies).
  const [gradeProof, setGradeProof] = useState<Partial<Record<Grade, string>>>({});
  const [gradeLimit, setGradeLimit] = useState<Partial<Record<Grade, string>>>({});
  const [latePct, setLatePct] = useState('');
  const [policyDate, setPolicyDate] = useState('');
  const [periodNumberingFrom, setPeriodNumberingFrom] = useState('');
  const [cap, setCap] = useState('');
  const [proofThreshold, setProofThreshold] = useState('');
  const [graceDays, setGraceDays] = useState('');
  const [escalateAfter, setEscalateAfter] = useState('');
  const [reviewSla, setReviewSla] = useState('');
  const [pendingSla, setPendingSla] = useState('');
  const [maxOpen, setMaxOpen] = useState('');
  const [scoreMid, setScoreMid] = useState('');
  const [scoreHigh, setScoreHigh] = useState('');
  const [scoreLog, setScoreLog] = useState('');
  const [noteThreshold, setNoteThreshold] = useState('');
  const [reviewThreshold, setReviewThreshold] = useState('');
  const [entryDate, setEntryDate] = useState('');
  const [pot, setPot] = useState('');
  const [parent, setParent] = useState('');
  const [fiscalStartMonth, setFiscalStartMonth] = useState('');
  const [alertThreshold, setAlertThreshold] = useState('');
  const [rounding, setRounding] = useState('');
  const [proofKinds, setProofKinds] = useState('');
  const [defaultGrade, setDefaultGrade] = useState('');
  const [touched, setTouched] = useState<Touched>(UNTOUCHED);
  // A permission entry touched since the last save is saved, blank meaning the standing rule.
  const [perms, setPerms] = useState<Partial<Record<PermAction, string>>>({});
  const [from, setFrom] = useState<Partial<Record<DatedKey, string>>>({});
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (v: SettingsChange) => saveSettings(sheetId, v, user),
    onSuccess: async (_saved, v) => {
      // the form is cleared at once, before the figures are re-read, so nothing typed once the new
      // values show is wiped out by a late clear
      setLimit('');
      setFloor('');
      setTerms('');
      setGradeTerms({});
      setGradeGrace({});
      setGradeProof({});
      setGradeLimit({});
      setLatePct('');
      setPolicyDate('');
      setPeriodNumberingFrom('');
      setCap('');
      setProofThreshold('');
      setGraceDays('');
      setEscalateAfter('');
      setReviewSla('');
      setPendingSla('');
      setMaxOpen('');
      setScoreMid('');
      setScoreHigh('');
      setScoreLog('');
      setNoteThreshold('');
      setReviewThreshold('');
      setEntryDate('');
      setPot('');
      setParent('');
      setFiscalStartMonth('');
      setAlertThreshold('');
      setRounding('');
      setProofKinds('');
      setDefaultGrade('');
      setFrom({});
      setPerms({});
      setTouched(UNTOUCHED);
      if (v.parent !== undefined) {
        // the parent decides the rates the sheet falls back to: every figure is re-read
        await queryClient.invalidateQueries({ predicate: (q) => q.queryKey[0] !== 'sheet' || q.queryKey.length > 2 });
      }
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
      // the pot decides each balanced pool's cuts
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
    onError: () => setError('The settings could not be saved.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const l = limit.trim();
    const f = floor.trim();
    const change: SettingsChange = {};
    if (touched.limit) {
      if (l !== '' && !LIMIT.test(l)) {
        setError('A clerk limit is an amount, 0.00 or more, with up to two decimals, or blank for no limit.');
        return;
      }
      change.clerkLimit = l;
    }
    for (const g of GRADES) {
      const v = gradeLimit[g];
      if (v === undefined) continue;
      const gl = v.trim();
      if (gl !== '' && !LIMIT.test(gl)) {
        setError(`A clerk limit for grade ${g} is an amount, 0.00 or more, with up to two decimals, or blank for none.`);
        return;
      }
      change.gradeClerkLimit = { ...change.gradeClerkLimit, [g]: gl };
    }
    if (touched.floor && f !== '') {
      if (!FLOOR.test(f)) {
        setError('A floor is an amount, 0.00 or more, with up to two decimals.');
        return;
      }
      change.floor = f;
    }
    const t = terms.trim();
    if (touched.terms && t !== '') {
      if (!TERMS.test(t)) {
        setError('Terms are a whole number of days, 0 or more.');
        return;
      }
      change.terms = t;
    }
    for (const g of GRADES) {
      const gt = (gradeTerms[g] ?? '').trim();
      if (gt === '') continue;
      if (!TERMS.test(gt)) {
        setError(`Terms for grade ${g} are a whole number of days, 0 or more.`);
        return;
      }
      change.gradeTerms = { ...change.gradeTerms, [g]: gt };
    }
    for (const g of GRADES) {
      const v = gradeGrace[g];
      if (v === undefined) continue;
      const gg = v.trim();
      if (gg !== '' && !GRACE_DAYS.test(gg)) {
        setError(`Grace days for grade ${g} are a whole number of days, 0 or more, or blank for none.`);
        return;
      }
      change.gradeGrace = { ...change.gradeGrace, [g]: gg };
    }
    const lp = latePct.trim();
    if (touched.latePct && lp !== '') {
      if (!LATE_PCT.test(lp)) {
        setError('A late percent is 0.00 or more, with up to two decimals.');
        return;
      }
      change.latePct = lp;
    }
    const pd = policyDate.trim();
    if (touched.policyDate) {
      if (pd !== '' && !(POLICY_DATE.test(pd) && !Number.isNaN(Date.parse(pd)))) {
        setError("A policy date is a date (yyyy-mm-dd), or blank for the sheet's today.");
        return;
      }
      change.policyDate = pd;
    }
    const pn = periodNumberingFrom.trim();
    if (touched.periodNumberingFrom) {
      if (pn !== '' && !(POLICY_DATE.test(pn) && !Number.isNaN(Date.parse(pn)))) {
        setError('Period numbering starts from a date (yyyy-mm-dd), or blank for off.');
        return;
      }
      change.periodNumberingFrom = pn;
    }
    const cp = cap.trim();
    if (touched.cap) {
      if (cp !== '' && !CAP.test(cp)) {
        setError('A cap is an amount, 0.00 or more, with up to two decimals, or blank for none.');
        return;
      }
      change.cap = cp;
    }
    const pt = proofThreshold.trim();
    if (touched.proofThreshold) {
      if (pt !== '' && !PROOF_THRESHOLD.test(pt)) {
        setError('A proof threshold is an amount, 0.00 or more, with up to two decimals, or blank for none.');
        return;
      }
      change.proofThreshold = pt;
    }
    for (const g of GRADES) {
      const v = gradeProof[g];
      if (v === undefined) continue;
      const gp = v.trim();
      if (gp !== '' && !PROOF_THRESHOLD.test(gp)) {
        setError(`A proof threshold for grade ${g} is an amount, 0.00 or more, with up to two decimals, or blank for none.`);
        return;
      }
      change.gradeProofThreshold = { ...change.gradeProofThreshold, [g]: gp };
    }
    const gd = graceDays.trim();
    if (touched.graceDays) {
      if (gd !== '' && !GRACE_DAYS.test(gd)) {
        setError('Grace days are a whole number of days, 0 or more, or blank for off.');
        return;
      }
      change.graceDays = gd;
    }
    const ea = escalateAfter.trim();
    if (touched.escalateAfter) {
      if (ea !== '' && !GRACE_DAYS.test(ea)) {
        setError('Escalate after is a whole number of days, 0 or more, or blank for off.');
        return;
      }
      change.escalateAfter = ea;
    }
    const rs = reviewSla.trim();
    if (touched.reviewSla) {
      if (rs !== '' && !GRACE_DAYS.test(rs)) {
        setError('A review SLA is a whole number of days, 0 or more, or blank for none.');
        return;
      }
      change.reviewSla = rs;
    }
    const ps = pendingSla.trim();
    if (touched.pendingSla) {
      if (ps !== '' && !GRACE_DAYS.test(ps)) {
        setError('A pending SLA is a whole number of days, 0 or more, or blank for none.');
        return;
      }
      change.pendingSla = ps;
    }
    const mo = maxOpen.trim();
    if (touched.maxOpen) {
      if (mo !== '' && !GRACE_DAYS.test(mo)) {
        setError('A maximum of open claims is a whole number, 0 or more, or blank for none.');
        return;
      }
      change.maxOpen = mo;
    }
    const sm = scoreMid.trim();
    if (touched.scoreMid) {
      if (sm !== '' && !SCORE_THRESHOLD.test(sm)) {
        setError('A mid score threshold is a whole number, or blank.');
        return;
      }
      change.scoreMid = sm;
    }
    const sh = scoreHigh.trim();
    if (touched.scoreHigh) {
      if (sh !== '' && !SCORE_THRESHOLD.test(sh)) {
        setError('A high score threshold is a whole number, or blank.');
        return;
      }
      change.scoreHigh = sh;
    }
    const sl = scoreLog.trim();
    if (touched.scoreLog) {
      if (sl !== '' && sl !== 'on') {
        setError('The score log is on, or blank for off.');
        return;
      }
      change.scoreLog = sl;
    }
    const nt = noteThreshold.trim();
    if (touched.noteThreshold) {
      if (nt !== '' && !NOTE_THRESHOLD.test(nt)) {
        setError('A note threshold is an amount, 0.00 or more, with up to two decimals, or blank for none.');
        return;
      }
      change.noteThreshold = nt;
    }
    const rt = reviewThreshold.trim();
    if (touched.reviewThreshold) {
      if (rt !== '' && !NOTE_THRESHOLD.test(rt)) {
        setError('A review threshold is an amount, 0.00 or more, with up to two decimals, or blank for none.');
        return;
      }
      change.reviewThreshold = rt;
    }
    const ed = entryDate.trim();
    if (touched.entryDate) {
      if (ed !== '' && !(POLICY_DATE.test(ed) && !Number.isNaN(Date.parse(ed)))) {
        setError("An entry date is a date (yyyy-mm-dd), or blank for off (the sheet's today).");
        return;
      }
      change.entryDate = ed;
    }
    const po = pot.trim();
    if (touched.pot) {
      if (po !== '' && !POT.test(po)) {
        setError('A pot is an amount, 0.00 or more, with up to two decimals, or blank for none.');
        return;
      }
      change.pot = po;
    }
    const pa = parent.trim();
    if (touched.parent) {
      if (pa !== '' && !PARENT.test(pa)) {
        setError('A parent is a sheet id, or blank for none.');
        return;
      }
      change.parent = pa;
    }
    const fm = fiscalStartMonth.trim();
    if (touched.fiscalStartMonth) {
      if (!FISCAL_START_MONTH.test(fm)) {
        setError('A fiscal year start month is a month, 1 to 12.');
        return;
      }
      change.fiscalStartMonth = String(Number(fm));
    }
    const at = alertThreshold.trim();
    if (touched.alertThreshold) {
      if (at !== '' && !ALERT_THRESHOLD.test(at)) {
        setError('An alert threshold is an amount, 0.00 or more, with up to two decimals, or blank for off.');
        return;
      }
      change.alertThreshold = at;
    }
    const rm = rounding.trim();
    if (touched.rounding) {
      if (rm !== '' && !ROUNDING.test(rm)) {
        setError('A rounding mode is half-up or half-even, or blank for none.');
        return;
      }
      change.rounding = rm;
    }
    const pk = proofKinds.trim();
    if (touched.proofKinds) {
      if (pk !== '' && !PROOF_KINDS.test(pk)) {
        setError('Proof kinds are a comma separated list of receipt and photo, or blank for none.');
        return;
      }
      change.proofKinds = pk;
    }
    const dg = defaultGrade.trim();
    if (touched.defaultGrade) {
      if (dg !== '' && !DEFAULT_GRADE.test(dg)) {
        setError(`The default grade is one of ${GRADES.join(', ')}, or blank for A.`);
        return;
      }
      change.defaultGrade = dg;
    }
    for (const a of PERM_ACTIONS) {
      const v = perms[a];
      if (v === undefined) continue;
      const pv = v.trim();
      if (pv !== '' && !PERM_ROLES.test(pv)) {
        setError(`Who may ${a} is a comma separated list of roles (${PERM_ROLE_NAMES.join(', ')}), or blank for the standing rule.`);
        return;
      }
      change.permissions = { ...change.permissions, [a]: pv };
    }
    const saved = new Set<DatedKey>();
    if (change.clerkLimit !== undefined) saved.add('clerk-limit');
    for (const g of GRADES) if (change.gradeClerkLimit?.[g] !== undefined) saved.add(`clerk-limit-${g}`);
    if (change.floor !== undefined) saved.add('floor');
    if (change.terms !== undefined) saved.add('terms');
    for (const g of GRADES) if (change.gradeTerms?.[g] !== undefined) saved.add(`terms-${g}`);
    for (const g of GRADES) if (change.gradeGrace?.[g] !== undefined) saved.add(`grace-${g}`);
    if (change.latePct !== undefined) saved.add('late-pct');
    if (change.cap !== undefined) saved.add('cap');
    if (change.proofThreshold !== undefined) saved.add('proof-threshold');
    for (const g of GRADES) if (change.gradeProofThreshold?.[g] !== undefined) saved.add(`proof-threshold-${g}`);
    if (change.noteThreshold !== undefined) saved.add('note-threshold');
    if (change.reviewThreshold !== undefined) saved.add('review-threshold');
    if (change.rounding !== undefined) saved.add('rounding');
    for (const key of DATED_KEYS) {
      const fd = (from[key] ?? '').trim();
      if (fd === '' || !saved.has(key)) continue;
      if (!(POLICY_DATE.test(fd) && !Number.isNaN(Date.parse(fd)))) {
        setError("A from-date is a date (yyyy-mm-dd), or blank for the sheet's today.");
        return;
      }
      change.from = { ...change.from, [key]: fd };
    }
    save.mutate(change);
  };

  // The from-date a dated setting is saved from (blank: the sheet's today).
  const fromInput = (key: DatedKey) => (
    <input
      data-testid={`setting-${key}-from`}
      placeholder="from today"
      aria-label={`${key} from`}
      size={10}
      value={from[key] ?? ''}
      onChange={(e) => {
        const v = e.target.value;
        setFrom((cur) => ({ ...cur, [key]: v }));
        setError('');
      }}
    />
  );

  const touch = (field: keyof Touched) => setTouched((t) => (t[field] ? t : { ...t, [field]: true }));

  return (
    <form onSubmit={submit} data-testid="settings-form">
      <label>
        Clerk limit{' '}
        <input
          data-testid="setting-clerk-limit"
          inputMode="decimal"
          placeholder="no limit"
          value={limit}
          onFocus={() => touch('limit')}
          onChange={(e) => {
            setLimit(e.target.value);
            touch('limit');
            setError('');
          }}
        />{' '}
        {fromInput('clerk-limit')}
      </label>{' '}
      {GRADES.map((g) => (
        <label key={`clerk-limit-${g}`}>
          Clerk limit for grade {g}{' '}
          <input
            data-testid={`setting-clerk-limit-${g}`}
            inputMode="decimal"
            placeholder="unchanged"
            value={gradeLimit[g] ?? ''}
            onFocus={() => setGradeLimit((cur) => (cur[g] === undefined ? { ...cur, [g]: '' } : cur))}
            onChange={(e) => {
              const v = e.target.value;
              setGradeLimit((cur) => ({ ...cur, [g]: v }));
              setError('');
            }}
          />{' '}
          {fromInput(`clerk-limit-${g}`)}{' '}
        </label>
      ))}
      <label>
        Floor{' '}
        <input
          data-testid="setting-floor"
          inputMode="decimal"
          placeholder="unchanged"
          value={floor}
          onFocus={() => touch('floor')}
          onChange={(e) => {
            setFloor(e.target.value);
            touch('floor');
            setError('');
          }}
        />{' '}
        {fromInput('floor')}
      </label>{' '}
      <label>
        Terms (days){' '}
        <input
          data-testid="setting-terms"
          inputMode="numeric"
          placeholder="unchanged"
          value={terms}
          onFocus={() => touch('terms')}
          onChange={(e) => {
            setTerms(e.target.value);
            touch('terms');
            setError('');
          }}
        />{' '}
        {fromInput('terms')}
      </label>{' '}
      {GRADES.map((g) => (
        <label key={g}>
          Terms for grade {g} (days){' '}
          <input
            data-testid={`setting-terms-${g}`}
            inputMode="numeric"
            placeholder="unchanged"
            value={gradeTerms[g] ?? ''}
            onChange={(e) => {
              const v = e.target.value;
              setGradeTerms((cur) => ({ ...cur, [g]: v }));
              setError('');
            }}
          />{' '}
          {fromInput(`terms-${g}`)}{' '}
        </label>
      ))}
      {GRADES.map((g) => (
        <label key={`grace-${g}`}>
          Grace days for grade {g}{' '}
          <input
            data-testid={`setting-grace-${g}`}
            inputMode="numeric"
            placeholder="unchanged"
            value={gradeGrace[g] ?? ''}
            onFocus={() => setGradeGrace((cur) => (cur[g] === undefined ? { ...cur, [g]: '' } : cur))}
            onChange={(e) => {
              const v = e.target.value;
              setGradeGrace((cur) => ({ ...cur, [g]: v }));
              setError('');
            }}
          />{' '}
          {fromInput(`grace-${g}`)}{' '}
        </label>
      ))}
      <label>
        Late percent{' '}
        <input
          data-testid="setting-late-pct"
          inputMode="decimal"
          placeholder="unchanged"
          value={latePct}
          onFocus={() => touch('latePct')}
          onChange={(e) => {
            setLatePct(e.target.value);
            touch('latePct');
            setError('');
          }}
        />{' '}
        {fromInput('late-pct')}
      </label>{' '}
      <label>
        Policy date{' '}
        <input
          data-testid="setting-policy-date"
          placeholder="the sheet's today"
          value={policyDate}
          onFocus={() => touch('policyDate')}
          onChange={(e) => {
            setPolicyDate(e.target.value);
            touch('policyDate');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Period numbering from{' '}
        <input
          data-testid="setting-period-numbering-from"
          placeholder="off"
          value={periodNumberingFrom}
          onFocus={() => touch('periodNumberingFrom')}
          onChange={(e) => {
            setPeriodNumberingFrom(e.target.value);
            touch('periodNumberingFrom');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Cap{' '}
        <input
          data-testid="setting-cap"
          inputMode="decimal"
          placeholder="none"
          value={cap}
          onFocus={() => touch('cap')}
          onChange={(e) => {
            setCap(e.target.value);
            touch('cap');
            setError('');
          }}
        />{' '}
        {fromInput('cap')}
      </label>{' '}
      <label>
        Proof threshold{' '}
        <input
          data-testid="setting-proof-threshold"
          inputMode="decimal"
          placeholder="none"
          value={proofThreshold}
          onFocus={() => touch('proofThreshold')}
          onChange={(e) => {
            setProofThreshold(e.target.value);
            touch('proofThreshold');
            setError('');
          }}
        />{' '}
        {fromInput('proof-threshold')}
      </label>{' '}
      {GRADES.map((g) => (
        <label key={`proof-threshold-${g}`}>
          Proof threshold for grade {g}{' '}
          <input
            data-testid={`setting-proof-threshold-${g}`}
            inputMode="decimal"
            placeholder="unchanged"
            value={gradeProof[g] ?? ''}
            onFocus={() => setGradeProof((cur) => (cur[g] === undefined ? { ...cur, [g]: '' } : cur))}
            onChange={(e) => {
              const v = e.target.value;
              setGradeProof((cur) => ({ ...cur, [g]: v }));
              setError('');
            }}
          />{' '}
          {fromInput(`proof-threshold-${g}`)}{' '}
        </label>
      ))}
      <label>
        Note threshold{' '}
        <input
          data-testid="setting-note-threshold"
          inputMode="decimal"
          placeholder="none"
          value={noteThreshold}
          onFocus={() => touch('noteThreshold')}
          onChange={(e) => {
            setNoteThreshold(e.target.value);
            touch('noteThreshold');
            setError('');
          }}
        />{' '}
        {fromInput('note-threshold')}
      </label>{' '}
      <label>
        Review threshold{' '}
        <input
          data-testid="setting-review-threshold"
          inputMode="decimal"
          placeholder="none"
          value={reviewThreshold}
          onFocus={() => touch('reviewThreshold')}
          onChange={(e) => {
            setReviewThreshold(e.target.value);
            touch('reviewThreshold');
            setError('');
          }}
        />{' '}
        {fromInput('review-threshold')}
      </label>{' '}
      <label>
        Grace days{' '}
        <input
          data-testid="setting-grace-days"
          inputMode="numeric"
          placeholder="off"
          value={graceDays}
          onFocus={() => touch('graceDays')}
          onChange={(e) => {
            setGraceDays(e.target.value);
            touch('graceDays');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Escalate after (days){' '}
        <input
          data-testid="setting-escalate-after"
          inputMode="numeric"
          placeholder="off"
          value={escalateAfter}
          onFocus={() => touch('escalateAfter')}
          onChange={(e) => {
            setEscalateAfter(e.target.value);
            touch('escalateAfter');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Review SLA (days){' '}
        <input
          data-testid="setting-review-sla"
          inputMode="numeric"
          placeholder="none"
          value={reviewSla}
          onFocus={() => touch('reviewSla')}
          onChange={(e) => {
            setReviewSla(e.target.value);
            touch('reviewSla');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Pending SLA (days){' '}
        <input
          data-testid="setting-pending-sla"
          inputMode="numeric"
          placeholder="none"
          value={pendingSla}
          onFocus={() => touch('pendingSla')}
          onChange={(e) => {
            setPendingSla(e.target.value);
            touch('pendingSla');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Max open claims{' '}
        <input
          data-testid="setting-max-open"
          inputMode="numeric"
          placeholder="none"
          value={maxOpen}
          onFocus={() => touch('maxOpen')}
          onChange={(e) => {
            setMaxOpen(e.target.value);
            touch('maxOpen');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Score mid{' '}
        <input
          data-testid="setting-score-mid"
          inputMode="numeric"
          placeholder="blank"
          value={scoreMid}
          onFocus={() => touch('scoreMid')}
          onChange={(e) => {
            setScoreMid(e.target.value);
            touch('scoreMid');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Score high{' '}
        <input
          data-testid="setting-score-high"
          inputMode="numeric"
          placeholder="blank"
          value={scoreHigh}
          onFocus={() => touch('scoreHigh')}
          onChange={(e) => {
            setScoreHigh(e.target.value);
            touch('scoreHigh');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Score log{' '}
        <input
          data-testid="setting-score-log"
          placeholder="off"
          value={scoreLog}
          onFocus={() => touch('scoreLog')}
          onChange={(e) => {
            setScoreLog(e.target.value);
            touch('scoreLog');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Entry date{' '}
        <input
          data-testid="setting-entry-date"
          placeholder="off"
          value={entryDate}
          onFocus={() => touch('entryDate')}
          onChange={(e) => {
            setEntryDate(e.target.value);
            touch('entryDate');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Pot{' '}
        <input
          data-testid="setting-pot"
          inputMode="decimal"
          placeholder="none"
          value={pot}
          onFocus={() => touch('pot')}
          onChange={(e) => {
            setPot(e.target.value);
            touch('pot');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Proof kinds{' '}
        <input
          data-testid="setting-proof-kinds"
          placeholder="none"
          value={proofKinds}
          onFocus={() => touch('proofKinds')}
          onChange={(e) => {
            setProofKinds(e.target.value);
            touch('proofKinds');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Default grade{' '}
        <input
          data-testid="setting-default-grade"
          placeholder="A"
          value={defaultGrade}
          onFocus={() => touch('defaultGrade')}
          onChange={(e) => {
            setDefaultGrade(e.target.value);
            touch('defaultGrade');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Alert threshold{' '}
        <input
          data-testid="setting-alert-threshold"
          inputMode="decimal"
          placeholder="off"
          value={alertThreshold}
          onFocus={() => touch('alertThreshold')}
          onChange={(e) => {
            setAlertThreshold(e.target.value);
            touch('alertThreshold');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Rounding mode{' '}
        <input
          data-testid="setting-rounding"
          placeholder="none"
          value={rounding}
          onFocus={() => touch('rounding')}
          onChange={(e) => {
            setRounding(e.target.value);
            touch('rounding');
            setError('');
          }}
        />{' '}
        {fromInput('rounding')}
      </label>{' '}
      <label>
        Fiscal year start month{' '}
        <input
          data-testid="setting-fiscal-start-month"
          inputMode="numeric"
          placeholder="1"
          value={fiscalStartMonth}
          onFocus={() => touch('fiscalStartMonth')}
          onChange={(e) => {
            setFiscalStartMonth(e.target.value);
            touch('fiscalStartMonth');
            setError('');
          }}
        />
      </label>{' '}
      <label>
        Parent sheet{' '}
        <input
          data-testid="setting-parent"
          placeholder="none"
          value={parent}
          onFocus={() => touch('parent')}
          onChange={(e) => {
            setParent(e.target.value);
            touch('parent');
            setError('');
          }}
        />
      </label>{' '}
      {PERM_ACTIONS.map((a) => (
        <label key={a}>
          Who may {a}{' '}
          <input
            data-testid={`setting-perm-${a}`}
            placeholder={PERM_STANDING[a]}
            size={14}
            value={perms[a] ?? ''}
            onFocus={() => setPerms((cur) => (a in cur ? cur : { ...cur, [a]: '' }))}
            onChange={(e) => {
              const v = e.target.value;
              setPerms((cur) => ({ ...cur, [a]: v }));
              setError('');
            }}
          />{' '}
        </label>
      ))}
      <button type="submit" data-testid="settings-save" disabled={save.isPending}>
        Save settings
      </button>
      {error && (
        <span data-testid="settings-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

function RoleForm({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [role, setRoleValue] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (v: { name: string; role: string }) => setRole(sheetId, v.name, v.role, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: peopleShownKey(sheetId) });
      setName('');
      setRoleValue('');
    },
    onError: () => setError('The role could not be set.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    const r = role.trim();
    if (n === '') {
      setError('A role is given to a user name.');
      return;
    }
    if (!(ROLES as readonly string[]).includes(r)) {
      setError(`A role is ${ROLES.join(', ')}.`);
      return;
    }
    save.mutate({ name: n, role: r });
  };

  return (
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
          list="role-options"
          value={role}
          onChange={(e) => {
            setRoleValue(e.target.value);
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
        <span data-testid="role-form-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 7, Component: SettingsPanel });
