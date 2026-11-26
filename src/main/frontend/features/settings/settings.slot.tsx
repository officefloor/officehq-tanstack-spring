import { useFigure } from '../locale/useLocale';
import { useRef, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheetToday } from '../sheet/useSheet';
import { settingsKey, useSettings, valueOn } from './useSettings';
import { PERM_ACTIONS } from './useSettings';
import { poolsKey } from '../pools/usePools';
import { periodsKey } from '../periods/usePeriods';
import type { DatedKey, PermAction, Settings } from './useSettings';

type GradeKey = 'terms-A' | 'terms-B' | 'terms-C';
type PermKey = `perm-${PermAction}`;
type Key = DatedKey | 'policy-date' | 'period-numbering-from' | 'grace-days' | 'escalate-after' | 'max-open' | 'review-sla' | 'pending-sla' | 'score-mid' | 'score-high' | 'score-log' | 'entry-date' | 'pot' | 'parent' | 'fiscal-start-month' | 'alert-threshold' | 'proof-kinds' | 'default-grade' | PermKey;

const isPerm = (key: Key): key is PermKey => key.startsWith('perm-');
const actionOf = (key: PermKey) => key.slice('perm-'.length) as PermAction;

/** Whether a key's value is dated (saved from a from-date); the policy date, period numbering from and the permissions are not. */
const isDated = (key: Key): key is DatedKey =>
  key !== 'policy-date' && key !== 'period-numbering-from' && key !== 'grace-days' && key !== 'escalate-after' && key !== 'max-open' && key !== 'review-sla' && key !== 'pending-sla' && key !== 'score-mid' && key !== 'score-high' && key !== 'score-log' && key !== 'entry-date' && key !== 'pot' && key !== 'parent' && key !== 'fiscal-start-month' && key !== 'alert-threshold' && key !== 'proof-kinds' && key !== 'default-grade' && !isPerm(key);

/** Who may take each action while its permission entry is blank. */
const STANDING: Record<PermAction, string> = {
  open: 'clerk,steward', settle: 'clerk,steward', void: 'clerk,steward', close: 'clerk,steward',
  reassign: 'steward', reopen: 'steward', today: 'clerk,steward',
};

/** The grades that may have terms of their own. */
const GRADE_TERMS: { key: GradeKey; grade: 'A' | 'B' | 'C' }[] = [
  { key: 'terms-A', grade: 'A' }, { key: 'terms-B', grade: 'B' }, { key: 'terms-C', grade: 'C' },
];

/** The grades that may have grace days. */
const GRADE_GRACE: { key: 'grace-A' | 'grace-B' | 'grace-C'; grade: 'A' | 'B' | 'C' }[] = [
  { key: 'grace-A', grade: 'A' }, { key: 'grace-B', grade: 'B' }, { key: 'grace-C', grade: 'C' },
];

/** The grades that may have a proof threshold of their own. */
const GRADE_PROOF: { key: 'proof-threshold-A' | 'proof-threshold-B' | 'proof-threshold-C'; grade: 'A' | 'B' | 'C' }[] = [
  { key: 'proof-threshold-A', grade: 'A' }, { key: 'proof-threshold-B', grade: 'B' }, { key: 'proof-threshold-C', grade: 'C' },
];

/** The grades that may have a clerk limit of their own. */
const GRADE_CLERK: { key: 'clerk-limit-A' | 'clerk-limit-B' | 'clerk-limit-C'; grade: 'A' | 'B' | 'C' }[] = [
  { key: 'clerk-limit-A', grade: 'A' }, { key: 'clerk-limit-B', grade: 'B' }, { key: 'clerk-limit-C', grade: 'C' },
];

type SaveBody = {
  clerkLimit: string | null; floor: string | null; terms: string | null; latePct: string | null;
  policyDate: string | null; periodNumberingFrom: string | null;
  termsA: string | null; termsB: string | null; termsC: string | null; cap: string | null; proofThreshold: string | null; noteThreshold: string | null; graceDays: string | null; escalateAfter: string | null; maxOpen: string | null; reviewSla: string | null; pendingSla: string | null; scoreMid: string | null; scoreHigh: string | null; scoreLog: string | null; entryDate: string | null; pot: string | null; parent: string | null; fiscalStartMonth: string | null; alertThreshold: string | null; proofKinds: string | null; defaultGrade: string | null;
  graceA: string | null; graceB: string | null; graceC: string | null;
  proofThresholdA: string | null; proofThresholdB: string | null; proofThresholdC: string | null; rounding: string | null; reviewThreshold: string | null;
  clerkLimitA: string | null; clerkLimitB: string | null; clerkLimitC: string | null; keys: Key[];
  /** The from-date typed for each dated key saved (absent: the sheet's today). */
  from: Partial<Record<DatedKey, string>>;
  /** Each permission entry typed, by action (null: blank, the standing rule). */
  permissions: Partial<Record<PermAction, string | null>>; user: string;
};

/**
 * The sheet's settings, each with the value in force and a field that edits it:
 * - the clerk limit (blank: no limit). A clerk settles only a claim whose due is at or below it;
 *   a steward settles anything.
 * - the clerk limit of each grade (blank: none; dated): for a claim whose person has that grade on
 *   the sheet's today, the one in force on the sheet's today takes the sheet's clerk limit's place.
 * - the floor (starts at 1.00): a claim's live due is at least it. Figures already fixed (settled,
 *   bound by a statement, a closed period's total) are left as they are.
 * - the terms (starts at 14): a claim's due-by is the terms-th business day after its date (skipping
 *   Saturdays, Sundays and the sheet's holidays); an OPEN claim
 *   whose due-by is before the sheet's today is overdue. A claim's due-by is fixed when it is
 *   created; changing the terms later leaves it as it is.
 * - the terms of each grade (blank: the grade uses the sheet's terms): take the sheet's terms'
 *   place for a claim whose person has that grade on the claim's date.
 * - the late percent (starts at 0.00): an overdue claim's due gains this percent of its figure for
 *   every full 30 days it is overdue.
 * - the policy date (blank: the sheet's today): a claim dated before it rounds its live figures
 *   half up, one dated on or after it half to even (a correction by the date of the claim it
 *   corrects). Settled and stated figures are left as they are.
 * - period numbering from (blank: off): while it is a date and the sheet's today is on or after it,
 *   a claim opened is numbered within the period containing its date (<period>-<n>; X-<n> when none
 *   does). Claims opened before keep their sheet-wide numbers (FY<yyyy>-<n>), which continue if it is cleared.
 * - the cap (blank: none): it covers a person's due-total plus their cut total, so their due-total
 *   is at most the cap less their cut total (not below 0.00); what their figures add up to above
 *   that shows as their excess. Everything that adds up due-totals uses the capped figure.
 * - the proof threshold (blank: none): a claim whose due is above the one in force on its date
 *   cannot be settled or approved while it has no proof.
 * - the proof threshold of each grade (blank: none; dated): for a claim whose person has that grade
 *   on the claim's date, the one in force on the claim's date takes the sheet's proof threshold's place.
 * - the note threshold (blank: none): a claim whose due is above the one in force on its date
 *   cannot be opened (alone or in bulk) while its note is empty.
 * - the review threshold (blank: none; dated): a claim whose due is above the one in force on its
 *   date goes to REVIEW when opened (alone or in bulk) instead of OPEN, numbered only once a
 *   steward reviews it; until then it counts in no total.
 * - the rounding mode (blank: none; dated): half-up or half-even. A claim with one in force on its
 *   date (a correction: the corrected claim's) rounds its live figures that way; one with none
 *   rounds by the policy date.
 * - the grace days (blank: off; not dated): when the sheet's today is changed, each open period
 *   whose to-date plus them is before the new today is closed, as a close by hand would.
 * - the escalation gap (blank: off; not dated): reminding a claim whose previous reminder was at
 *   least this many days before the sheet's today escalates it (ESCALATE), once per claim ever.
 * - the review SLA (blank: none; not dated): a REVIEW claim whose review day (the sheet's today
 *   when it went to REVIEW) plus these days is before the sheet's today is review-late.
 * - the grace days of each grade (blank: none; dated): a claim whose person has that grade on the
 *   claim's date, with a grace in force on that date, is overdue only once its due-by plus them is
 *   before the sheet's today, and its late charge's 30-day boundaries count from there. Its due-by
 *   shown is unchanged.
 * - the entry date (blank: off; not dated): while set, a new claim's default date (the claim form,
 *   the quick-add bar, a pasted line with a blank date, a correction) in place of the sheet's today.
 * - the pot (blank: none; not dated): shared out over each balanced pool's members as their cuts.
 * - the alert threshold (blank: off; not dated): a person whose due-total rises above it is alerted
 *   (an ALERT audit line).
 * - the parent sheet (blank: none; not dated): a grade with no rate in force on a date here takes
 *   the parent's rate for that grade and date, then the parent's parent's, up to three levels up;
 *   then, for a clone, the rate of the sheet it was cloned from (and its parents and source).
 *   The sheet itself, a sheet never loaded, or one that has this sheet as an ancestor is refused.
 * - the fiscal year start month (1 to 12; blank: 1; not dated): a fiscal year runs twelve months
 *   from the first of it, and is named FY<yyyy> by the calendar year its first day falls in.
 * - the permission matrix: for each of open, settle, void, reassign, close, reopen and today, the roles
 *   that may take it, comma separated (clerk, steward). Blank keeps the standing rule: open, settle,
 *   void and close by clerk and steward; reassign and reopen by steward. Not dated. An action a role
 *   is not allowed is refused with its usual error.
 * The figures (all but the policy date and period numbering from) are dated: each has a from-date
 * field (blank: the sheet's today), and a save records the value from that date, keeping the values
 * recorded from other dates (one already recorded from the same date is replaced). A claim's floor,
 * late percent and terms are those in force on its date; the clerk limit and cap those in force on
 * the sheet's today. Each key shows the value in force on the sheet's today (before every
 * from-date: 1.00 floor, 0.00 late percent, 14 terms; nothing for the others).
 * Each field starts at the value in force; Save settings saves the fields that were typed in
 * (even when typed to the same value), and leaves the others as they are. A value below 0.00 or
 * with more than two decimals, a blank floor, or terms that are not a whole number of days (0 or
 * more), is refused (400). A save pressed while the last is still answering is kept and made once
 * it has: fields typed meanwhile are not lost, and a double press saves once.
 */
function SheetSettings({ sheetId, user }: { sheetId: string; user: string }) {
  const fig = useFigure();
  const settings = useSettings(sheetId);
  // What was typed in each field since the last save; undefined: untouched (shows the value in force).
  const [drafts, setDraftsState] = useState<Partial<Record<Key, string>>>({});
  // The drafts as last set, for a save made after another one settles (outside a render).
  const draftsRef = useRef(drafts);
  const setDrafts = (next: (d: Partial<Record<Key, string>>) => Partial<Record<Key, string>>) => {
    draftsRef.current = next(draftsRef.current);
    setDraftsState(draftsRef.current);
  };
  // The from-date typed for each dated key since the last save; undefined: untouched (blank).
  const [froms, setFromsState] = useState<Partial<Record<DatedKey, string>>>({});
  const fromsRef = useRef(froms);
  const setFroms = (next: (d: Partial<Record<DatedKey, string>>) => Partial<Record<DatedKey, string>>) => {
    fromsRef.current = next(fromsRef.current);
    setFromsState(fromsRef.current);
  };
  const today = useSheetToday(sheetId);
  // A save pressed while the last one was still answering: made once that one has settled.
  const queued = useRef(false);
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: SaveBody) =>
      putJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`, body),
    onSuccess: async (_data, body) => {
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
      if (body.keys.includes('fiscal-start-month')) await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      if (body.keys.includes('pot')) await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      // A new parent moves the rates (and so every figure) and the sheet's own view: re-read them all.
      if (body.keys.includes('parent')) await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
      // Clear the fields this save stored; one typed again since stays to be saved.
      setDrafts((d) => {
        const left: Partial<Record<Key, string>> = {};
        for (const k of Object.keys(d) as Key[]) {
          if (!(body.keys.includes(k) && d[k]?.trim() === sent(body, k))) left[k] = d[k];
        }
        return left;
      });
      // Clear the from-dates this save used; one typed again since stays.
      setFroms((d) => {
        const left: Partial<Record<DatedKey, string>> = {};
        for (const k of Object.keys(d) as DatedKey[]) {
          if (!(body.keys.includes(k) && (d[k]?.trim() ?? '') === (body.from[k] ?? ''))) left[k] = d[k];
        }
        return left;
      });
    },
    onSettled: (_data, error) => {
      if (!queued.current) return;
      queued.current = false;
      if (!error && Object.keys(draftsRef.current).length > 0) submit(bodyOf(draftsRef.current));
    },
  });
  const bodyOf = (d: Partial<Record<Key, string>>): SaveBody => ({
    clerkLimit: d['clerk-limit']?.trim() || null,
    floor: d.floor?.trim() || null,
    terms: d.terms?.trim() || null,
    latePct: d['late-pct']?.trim() || null,
    policyDate: d['policy-date']?.trim() || null,
    periodNumberingFrom: d['period-numbering-from']?.trim() || null,
    termsA: d['terms-A']?.trim() || null,
    termsB: d['terms-B']?.trim() || null,
    termsC: d['terms-C']?.trim() || null,
    cap: d.cap?.trim() || null,
    proofThreshold: d['proof-threshold']?.trim() || null,
    noteThreshold: d['note-threshold']?.trim() || null,
    graceDays: d['grace-days']?.trim() || null,
    escalateAfter: d['escalate-after']?.trim() || null,
    maxOpen: d['max-open']?.trim() || null,
    reviewSla: d['review-sla']?.trim() || null,
    pendingSla: d['pending-sla']?.trim() || null,
    scoreMid: d['score-mid']?.trim() || null,
    scoreHigh: d['score-high']?.trim() || null,
    scoreLog: d['score-log']?.trim() || null,
    entryDate: d['entry-date']?.trim() || null,
    pot: d.pot?.trim() || null,
    parent: d.parent?.trim() || null,
    fiscalStartMonth: d['fiscal-start-month']?.trim() || null,
    alertThreshold: d['alert-threshold']?.trim() || null,
    proofKinds: d['proof-kinds']?.trim() || null,
    defaultGrade: d['default-grade']?.trim() || null,
    graceA: d['grace-A']?.trim() || null,
    graceB: d['grace-B']?.trim() || null,
    graceC: d['grace-C']?.trim() || null,
    proofThresholdA: d['proof-threshold-A']?.trim() || null,
    proofThresholdB: d['proof-threshold-B']?.trim() || null,
    proofThresholdC: d['proof-threshold-C']?.trim() || null,
    rounding: d.rounding?.trim() || null,
    reviewThreshold: d['review-threshold']?.trim() || null,
    clerkLimitA: d['clerk-limit-A']?.trim() || null,
    clerkLimitB: d['clerk-limit-B']?.trim() || null,
    clerkLimitC: d['clerk-limit-C']?.trim() || null,
    permissions: Object.fromEntries((Object.keys(d) as Key[])
      .filter((k): k is PermKey => d[k] !== undefined && isPerm(k))
      .map((k) => [actionOf(k), d[k]!.trim() || null])),
    keys: (Object.keys(d) as Key[]).filter((k) => d[k] !== undefined),
    from: Object.fromEntries((Object.keys(d) as Key[])
      .filter((k): k is DatedKey => d[k] !== undefined && isDated(k) && !!fromsRef.current[k]?.trim())
      .map((k) => [k, fromsRef.current[k]!.trim()])),
    user,
  });

  // Each key's value in force on the sheet's today.
  const inForce = (key: DatedKey) => (settings.data === undefined ? '' : valueOn(settings.data, key, today) ?? '');
  const current: Record<Key, string> = {
    'clerk-limit': inForce('clerk-limit'),
    floor: inForce('floor'),
    terms: inForce('terms'),
    'late-pct': inForce('late-pct'),
    'policy-date': settings.data?.policyDate ?? '',
    'period-numbering-from': settings.data?.periodNumberingFrom ?? '',
    'terms-A': inForce('terms-A'),
    'terms-B': inForce('terms-B'),
    'terms-C': inForce('terms-C'),
    cap: inForce('cap'),
    'proof-threshold': inForce('proof-threshold'),
    'note-threshold': inForce('note-threshold'),
    'grace-days': settings.data?.graceDays == null ? '' : String(settings.data.graceDays),
    'escalate-after': settings.data?.escalateAfter == null ? '' : String(settings.data.escalateAfter),
    'max-open': settings.data?.maxOpen == null ? '' : String(settings.data.maxOpen),
    'review-sla': settings.data?.reviewSla == null ? '' : String(settings.data.reviewSla),
    'pending-sla': settings.data?.pendingSla == null ? '' : String(settings.data.pendingSla),
    'score-mid': settings.data?.scoreMid == null ? '' : String(settings.data.scoreMid),
    'score-high': settings.data?.scoreHigh == null ? '' : String(settings.data.scoreHigh),
    'score-log': settings.data?.scoreLog ? 'on' : '',
    'entry-date': settings.data?.entryDate ?? '',
    pot: settings.data?.pot ?? '',
    parent: settings.data?.parent ?? '',
    'fiscal-start-month': settings.data?.fiscalStartMonth == null ? '' : String(settings.data.fiscalStartMonth),
    'alert-threshold': settings.data?.alertThreshold ?? '',
    'proof-kinds': settings.data?.proofKinds ?? '',
    'default-grade': settings.data?.defaultGrade ?? '',
    'grace-A': inForce('grace-A'),
    'grace-B': inForce('grace-B'),
    'grace-C': inForce('grace-C'),
    'proof-threshold-A': inForce('proof-threshold-A'),
    'proof-threshold-B': inForce('proof-threshold-B'),
    'proof-threshold-C': inForce('proof-threshold-C'),
    rounding: inForce('rounding'),
    'review-threshold': inForce('review-threshold'),
    'clerk-limit-A': inForce('clerk-limit-A'),
    'clerk-limit-B': inForce('clerk-limit-B'),
    'clerk-limit-C': inForce('clerk-limit-C'),
    ...(Object.fromEntries(PERM_ACTIONS.map((a) => [`perm-${a}`, settings.data?.permissions?.[a] ?? ''])) as Record<PermKey, string>),
  };
  const type = (key: Key) => (e: { currentTarget: HTMLInputElement }) => {
    const value = e.currentTarget.value;
    setDrafts((d) => ({ ...d, [key]: value }));
    save.reset();
  };
  const typeFrom = (key: DatedKey) => (e: { currentTarget: HTMLInputElement }) => {
    const value = e.currentTarget.value;
    setFroms((d) => ({ ...d, [key]: value }));
    save.reset();
  };
  const field = (key: Key, placeholder: string, inputMode: 'decimal' | 'numeric' | 'text' = 'decimal') => (
    <>
    <input
      data-testid={`setting-${key}`}
      placeholder={placeholder}
      inputMode={inputMode}
      value={drafts[key] ?? current[key]}
      onChange={type(key)}
      // Typing a field's own value again (no change React reports) still marks it to be saved.
      onInput={type(key)}
      // Clearing a field that is already empty fires no input event; the key press still marks it.
      onKeyDown={(e) => {
        if (e.key === 'Delete' || e.key === 'Backspace') type(key)(e);
      }}
    />
    {isDated(key) && (
      <>
        {' '}from{' '}
        <input
          data-testid={`setting-${key}-from`}
          placeholder="Today (yyyy-mm-dd)"
          inputMode="text"
          value={froms[key] ?? ''}
          onChange={typeFrom(key)}
        />
      </>
    )}
    </>
  );

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        data-testid="settings-form"
        onSubmit={(e) => {
          e.preventDefault();
          if (save.isPending) {
            queued.current = true;
            return;
          }
          submit(bodyOf(draftsRef.current));
        }}
      >
        Policy version: <strong data-testid="policy-version">{settings.data?.policyVersion ?? 0}</strong>{' '}
        Clerk limit: <strong data-testid="setting-clerk-limit-current">{fig(current['clerk-limit'])}</strong>{' '}
        {field('clerk-limit', 'No limit')}{' '}
        {GRADE_CLERK.map(({ key, grade }) => (
          <span key={key}>
            Clerk limit grade {grade}: <strong data-testid={`setting-${key}-current`}>{fig(current[key])}</strong>{' '}
            {field(key, 'Sheet limit')}{' '}
          </span>
        ))}
        Floor: <strong data-testid="setting-floor-current">{fig(current['floor'])}</strong>{' '}
        {field('floor', '1.00')}{' '}
        Terms (business days): <strong data-testid="setting-terms-current">{fig(current['terms'])}</strong>{' '}
        {field('terms', '14', 'numeric')}{' '}
        {GRADE_TERMS.map(({ key, grade }) => (
          <span key={key}>
            Terms grade {grade}: <strong data-testid={`setting-${key}-current`}>{fig(current[key])}</strong>{' '}
            {field(key, 'Sheet terms', 'numeric')}{' '}
          </span>
        ))}
        Late percent: <strong data-testid="setting-late-pct-current">{fig(current['late-pct'])}</strong>{' '}
        {field('late-pct', '0.00')}{' '}
        Policy date: <strong data-testid="setting-policy-date-current">{fig(settings.data?.policyDate ?? '')}</strong>{' '}
        {field('policy-date', 'Today (yyyy-mm-dd)', 'text')}{' '}
        Period numbering from: <strong data-testid="setting-period-numbering-from-current">{fig(settings.data?.periodNumberingFrom ?? '')}</strong>{' '}
        {field('period-numbering-from', 'Off (yyyy-mm-dd)', 'text')}{' '}
        Cap: <strong data-testid="setting-cap-current">{fig(current['cap'])}</strong>{' '}
        {field('cap', 'No cap')}{' '}
        Proof threshold: <strong data-testid="setting-proof-threshold-current">{fig(current['proof-threshold'])}</strong>{' '}
        {field('proof-threshold', 'None')}{' '}
        Proof kinds: <strong data-testid="setting-proof-kinds-current">{current['proof-kinds']}</strong>{' '}
        {field('proof-kinds', 'None (receipt, photo)', 'text')}{' '}
        {GRADE_PROOF.map(({ key, grade }) => (
          <span key={key}>
            Proof threshold grade {grade}: <strong data-testid={`setting-${key}-current`}>{fig(current[key])}</strong>{' '}
            {field(key, 'Sheet threshold')}{' '}
          </span>
        ))}
        Note threshold: <strong data-testid="setting-note-threshold-current">{fig(current['note-threshold'])}</strong>{' '}
        {field('note-threshold', 'None')}{' '}
        Review threshold: <strong data-testid="setting-review-threshold-current">{fig(current['review-threshold'])}</strong>{' '}
        {field('review-threshold', 'None')}{' '}
        Rounding: <strong data-testid="setting-rounding-current">{fig(current.rounding)}</strong>{' '}
        {field('rounding', 'None (policy date)', 'text')}{' '}
        Grace days: <strong data-testid="setting-grace-days-current">{fig(current['grace-days'])}</strong>{' '}
        {field('grace-days', 'Off', 'numeric')}{' '}
        Escalate after (days): <strong data-testid="setting-escalate-after-current">{fig(current['escalate-after'])}</strong>{' '}
        {field('escalate-after', 'Off', 'numeric')}{' '}
        Max open claims per person: <strong data-testid="setting-max-open-current">{current['max-open']}</strong>{' '}
        {field('max-open', 'None', 'numeric')}{' '}
        Review SLA (days): <strong data-testid="setting-review-sla-current">{fig(current['review-sla'])}</strong>{' '}
        {field('review-sla', 'None', 'numeric')}{' '}
        Pending SLA (days): <strong data-testid="setting-pending-sla-current">{fig(current['pending-sla'])}</strong>{' '}
        {field('pending-sla', 'None', 'numeric')}{' '}
        Score mid threshold: <strong data-testid="setting-score-mid-current">{current['score-mid']}</strong>{' '}
        {field('score-mid', 'None', 'numeric')}{' '}
        Score high threshold: <strong data-testid="setting-score-high-current">{current['score-high']}</strong>{' '}
        {field('score-high', 'None', 'numeric')}{' '}
        Score log: <strong data-testid="setting-score-log-current">{current['score-log']}</strong>{' '}
        {field('score-log', 'Off (on)', 'text')}{' '}
        {GRADE_GRACE.map(({ key, grade }) => (
          <span key={key}>
            Grace days grade {grade}: <strong data-testid={`setting-${key}-current`}>{fig(current[key])}</strong>{' '}
            {field(key, 'None', 'numeric')}{' '}
          </span>
        ))}
        Entry date: <strong data-testid="setting-entry-date-current">{fig(current['entry-date'])}</strong>{' '}
        {field('entry-date', 'Off (yyyy-mm-dd)', 'text')}{' '}
        Pot: <strong data-testid="setting-pot-current">{fig(current.pot)}</strong>{' '}
        {field('pot', 'None')}{' '}
        Parent sheet: <strong data-testid="setting-parent-current">{fig(current.parent)}</strong>{' '}
        {field('parent', 'None', 'text')}{' '}
        Fiscal year start month: <strong data-testid="setting-fiscal-start-month-current">{fig(current['fiscal-start-month'])}</strong>{' '}
        {field('fiscal-start-month', '1', 'numeric')}{' '}
        Alert threshold: <strong data-testid="setting-alert-threshold-current">{fig(current['alert-threshold'])}</strong>{' '}
        {field('alert-threshold', 'Off')}{' '}
        Default grade: <strong data-testid="setting-default-grade-current">{current['default-grade']}</strong>{' '}
        {field('default-grade', 'A', 'text')}{' '}
        <fieldset data-testid="settings-permissions">
          <legend>Permissions (roles, comma separated; blank: the standing rule)</legend>
          {PERM_ACTIONS.map((a) => (
            <span key={a}>
              {a[0].toUpperCase() + a.slice(1)}: <strong data-testid={`setting-perm-${a}-current`}>{current[`perm-${a}`]}</strong>{' '}
              {field(`perm-${a}`, STANDING[a], 'text')}{' '}
            </span>
          ))}
        </fieldset>
        <button type="submit" data-testid="settings-save">
          Save settings
        </button>
        {save.isError && (
          <p role="alert" data-testid="settings-error">
            The clerk limit is blank (no limit) or an amount of 0.00 or more; the floor and the late
            percent are amounts of 0.00 or more; each with at most two decimals. A from-date is blank (the sheet's today) or a date, yyyy-mm-dd. The terms are a whole number of days, 0
            or more; a grade's terms are blank (the sheet's terms) or a whole number of days, 0 or more. The policy date is blank (the sheet's today) or a date, yyyy-mm-dd; period numbering from is blank (off) or a date, yyyy-mm-dd. The cap is blank (no cap) or an amount of 0.00 or more, with at most two decimals; so are the proof threshold, a grade's proof threshold, the note threshold and the review threshold (blank: none). The maximum of open claims per person is blank (none) or a whole number, 0 or more. The grace days, the escalation gap, the review SLA, the pending SLA, and a grade's grace days, are blank (off) or a whole number of days, 0 or more. The score thresholds are blank (none) or whole numbers. The score log is blank (off) or on. The entry date is blank (off) or a date, yyyy-mm-dd. The pot is blank (none) or an amount of 0.00 or more, with at most two decimals; so is the alert threshold (blank: off). The parent sheet is blank (none) or the id of a sheet that has been loaded, not this sheet nor one that has this sheet as a parent (or further up). The fiscal year start month is blank (1) or a whole number from 1 to 12. The rounding mode is blank (none: the policy date decides), half-up or half-even. A permission is blank (the standing rule) or a comma separated list of the roles clerk and steward. The proof kinds are blank (none) or a comma separated list of the kinds receipt and photo. The default grade is blank (A), A, B or C.
          </p>
        )}
      </form>
      {settings.isError && <p role="alert" data-testid="settings-read-error">The settings could not be read.</p>}
    </section>
  );
}

/** The value a save sent for a setting, as typed (trimmed); '' when it sent none. */
function sent(body: SaveBody, key: Key): string {
  if (isPerm(key)) return body.permissions[actionOf(key)] ?? '';
  const v = {
    'clerk-limit': body.clerkLimit, floor: body.floor, terms: body.terms, 'late-pct': body.latePct,
    'policy-date': body.policyDate, 'period-numbering-from': body.periodNumberingFrom,
    'terms-A': body.termsA, 'terms-B': body.termsB, 'terms-C': body.termsC, cap: body.cap, 'proof-threshold': body.proofThreshold, 'note-threshold': body.noteThreshold,
    'grace-days': body.graceDays,
    'escalate-after': body.escalateAfter,
    'max-open': body.maxOpen,
    'review-sla': body.reviewSla,
    'pending-sla': body.pendingSla,
    'score-mid': body.scoreMid,
    'score-high': body.scoreHigh,
    'score-log': body.scoreLog,
    'entry-date': body.entryDate,
    pot: body.pot,
    parent: body.parent,
    'fiscal-start-month': body.fiscalStartMonth,
    'alert-threshold': body.alertThreshold,
    'proof-kinds': body.proofKinds,
    'default-grade': body.defaultGrade,
    'grace-A': body.graceA, 'grace-B': body.graceB, 'grace-C': body.graceC,
    'proof-threshold-A': body.proofThresholdA, 'proof-threshold-B': body.proofThresholdB, 'proof-threshold-C': body.proofThresholdC,
    rounding: body.rounding,
    'review-threshold': body.reviewThreshold,
    'clerk-limit-A': body.clerkLimitA, 'clerk-limit-B': body.clerkLimitB, 'clerk-limit-C': body.clerkLimitC,
  }[key];
  return v ?? '';
}

export const contribution = SheetBody.fill({ order: 6, Component: SheetSettings });
