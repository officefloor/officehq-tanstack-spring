import { useRef, useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { GRADES } from '../people/usePeople';
import { PERM_ACTIONS, policyVersion, policyVersionOn, useSaveSettings, useSettings, type PermAction, type SettingsInput } from './useAccess';
import { Fig } from '../locale/Fig';
import { useClaims } from '../claims/useClaims';

type Key = keyof SettingsInput;
/** The settings that carry a figure: each is saved from a from-date. */
type Dated = 'clerkLimit' | 'floor' | 'terms' | 'latePct' | 'termsA' | 'termsB' | 'termsC' | 'cap' | 'proofThreshold' | 'noteThreshold'
  | 'graceA' | 'graceB' | 'graceC' | 'proofThresholdA' | 'proofThresholdB' | 'proofThresholdC' | 'rounding' | 'reviewThreshold'
  | 'clerkLimitA' | 'clerkLimitB' | 'clerkLimitC';
const fromKey = (key: Dated) => `${key}From` as Key;
const DATED: Dated[] = ['clerkLimit', 'floor', 'terms', 'latePct', 'termsA', 'termsB', 'termsC', 'cap', 'proofThreshold', 'noteThreshold',
  'graceA', 'graceB', 'graceC', 'proofThresholdA', 'proofThresholdB', 'proofThresholdC', 'rounding', 'reviewThreshold',
  'clerkLimitA', 'clerkLimitB', 'clerkLimitC'];
/** The permission matrix's field for the action: permOpen, permSettle, ... (not dated). */
const permKey = (action: PermAction) => `perm${action[0].toUpperCase()}${action.slice(1)}` as Key;
const EMPTY = Object.fromEntries(
  [...DATED, ...DATED.map(fromKey), 'policyDate', 'periodNumberingFrom', 'graceDays', 'entryDate', 'fiscalStartMonth', 'alertThreshold', 'escalateAfter', 'reviewSla', 'pendingSla', 'maxOpen', 'scoreMid', 'scoreHigh', 'scoreLog', 'proofKinds', 'defaultGrade', 'pot', 'parent', ...PERM_ACTIONS.map(permKey)].map((k) => [k, '']),
) as Record<Key, string>;

/**
 * The sheet's settings: the clerk limit, the floor, the terms (the sheet's, and each grade's own), the late percent and the rounding policy date and the period numbering from-date in force, the cap, the entry date (while set, the default date of a new claim), and the form that changes them.
 * Saving saves the settings whose fields were entered (focused or changed) since the last save;
 * the others are left as they are. A setting that carries a figure is saved from its from-date
 * (blank: the sheet's today); each shows the value in force on the sheet's today.
 */
function SheetSettings({ sheetId }: { sheetId: string }) {
  const current = useSettings(sheetId).data;
  const save = useSaveSettings(sheetId);
  const submitOnce = useSubmitOnce(save);
  const claims = useClaims(sheetId).data;
  const [policyShown, setPolicyShown] = useState(false);
  const [values, setValues] = useState<Record<Key, string>>(EMPTY);
  const [touched, setTouched] = useState<Set<Key>>(new Set());
  // the values as now entered, for a save that answers after fields were entered again
  const latest = useRef(values);
  latest.current = values;

  const touch = (key: Key) => setTouched((t) => (t.has(key) ? t : new Set(t).add(key)));

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const input: SettingsInput = {};
    for (const key of touched) if (!key.endsWith('From') || key === 'periodNumberingFrom') input[key] = values[key];
    // a dated setting saved goes with its from-date (blank: the sheet's today)
    for (const key of DATED) if (input[key] !== undefined) input[fromKey(key)] = values[fromKey(key)];
    // once saved, only fields entered again are saved next time (a field entered again while the
    // save was on its way stays entered); a refused save keeps them
    submitOnce(input, {
      onSuccess: () =>
        setTouched((t) => {
          const left = new Set(t);
          for (const key of Object.keys(input) as Key[]) {
            if (latest.current[key] === input[key]) left.delete(key);
          }
          for (const key of DATED) if (input[key] !== undefined) left.delete(fromKey(key));
          return left;
        }),
    });
  };

  const field = (key: Key, testid: string, placeholder: string) => (
    <input
      data-testid={testid}
      placeholder={placeholder}
      value={values[key]}
      onFocus={() => touch(key)}
      onChange={(e) => {
        const value = e.target.value;
        setValues((v) => ({ ...v, [key]: value }));
        touch(key);
        save.reset();
      }}
    />
  );

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <p>
        Policy version <span data-testid="policy-version">{policyVersion(current)}</span>{' '}
        <button type="button" data-testid="policy-show" onClick={() => setPolicyShown(true)}>
          Show policy versions
        </button>
      </p>
      {policyShown && (
        <ol data-testid="policy-lines">
          {(current?.policyChanges ?? []).map((c, i) => {
            // the claims whose policy version this is (a deleted claim is no longer counted)
            const count = (claims ?? []).filter((cl) => cl.status !== 'DELETED' && policyVersionOn(current, cl.date) === i + 1).length;
            return (
              <li key={i} data-testid="policy-line">
                {`${i + 1} ${c.from ?? 'start'} ${c.key}=${c.value ?? ''} ${count}`}
              </li>
            );
          })}
        </ol>
      )}
      <form data-testid="settings-form" onSubmit={submit}>
        <label>
          Clerk limit {field('clerkLimit', 'setting-clerk-limit', '0.00 (blank: no limit)')}
        </label>{' '}
        <label>
          from {field('clerkLimitFrom', 'setting-clerk-limit-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-clerk-limit-current"><Fig v={current?.clerkLimit} /></span>{' '}
        {GRADES.map((g) => {
          const key = `clerkLimit${g}` as const;
          return (
            <span key={g}>
              <label>
                Clerk limit grade {g} {field(key, `setting-clerk-limit-${g}`, '0.00 (blank: the sheet\'s)')}
              </label>{' '}
              <label>
                from {field(`clerkLimit${g}From`, `setting-clerk-limit-${g}-from`, 'yyyy-mm-dd (blank: today)')}
              </label>{' '}
              now <span data-testid={`setting-clerk-limit-${g}-current`}><Fig v={current?.[key]} /></span>{' '}
            </span>
          );
        })}
        <label>
          Floor {field('floor', 'setting-floor', '1.00')}
        </label>{' '}
        <label>
          from {field('floorFrom', 'setting-floor-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-floor-current"><Fig v={current?.floor} /></span>{' '}
        <label>
          Terms (business days) {field('terms', 'setting-terms', '14')}
        </label>{' '}
        <label>
          from {field('termsFrom', 'setting-terms-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-terms-current"><Fig v={current?.terms} /></span>{' '}
        {GRADES.map((g) => {
          const key = `terms${g}` as const;
          return (
            <span key={g}>
              <label>
                Terms grade {g} (business days) {field(key, `setting-terms-${g}`, 'blank: the sheet\'s terms')}
              </label>{' '}
              <label>
                from {field(`terms${g}From`, `setting-terms-${g}-from`, 'yyyy-mm-dd (blank: today)')}
              </label>{' '}
              now <span data-testid={`setting-terms-${g}-current`}><Fig v={current?.[key]} /></span>{' '}
            </span>
          );
        })}
        <label>
          Late percent {field('latePct', 'setting-late-pct', '0.00')}
        </label>{' '}
        <label>
          from {field('latePctFrom', 'setting-late-pct-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-late-pct-current"><Fig v={current?.latePct} /></span>{' '}
        <label>
          Policy date {field('policyDate', 'setting-policy-date', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-policy-date-current"><Fig v={current?.policyDate} /></span>{' '}
        <label>
          Rounding {field('rounding', 'setting-rounding', 'half-up or half-even (blank: by the policy date)')}
        </label>{' '}
        <label>
          from {field('roundingFrom', 'setting-rounding-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-rounding-current"><Fig v={current?.rounding} /></span>{' '}
        <label>
          Period numbering from {field('periodNumberingFrom', 'setting-period-numbering-from', 'yyyy-mm-dd (blank: off)')}
        </label>{' '}
        now <span data-testid="setting-period-numbering-from-current"><Fig v={current?.periodNumberingFrom} /></span>{' '}
        <label>
          Cap {field('cap', 'setting-cap', '0.00 (blank: none)')}
        </label>{' '}
        <label>
          from {field('capFrom', 'setting-cap-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-cap-current"><Fig v={current?.cap} /></span>{' '}
        <label>
          Proof threshold {field('proofThreshold', 'setting-proof-threshold', '0.00 (blank: none)')}
        </label>{' '}
        <label>
          from {field('proofThresholdFrom', 'setting-proof-threshold-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-proof-threshold-current"><Fig v={current?.proofThreshold} /></span>{' '}
        {GRADES.map((g) => {
          const key = `proofThreshold${g}` as const;
          return (
            <span key={g}>
              <label>
                Proof threshold grade {g} {field(key, `setting-proof-threshold-${g}`, '0.00 (blank: the sheet\'s)')}
              </label>{' '}
              <label>
                from {field(`proofThreshold${g}From`, `setting-proof-threshold-${g}-from`, 'yyyy-mm-dd (blank: today)')}
              </label>{' '}
              now <span data-testid={`setting-proof-threshold-${g}-current`}><Fig v={current?.[key]} /></span>{' '}
            </span>
          );
        })}
        <label>
          Note threshold {field('noteThreshold', 'setting-note-threshold', '0.00 (blank: none)')}
        </label>{' '}
        <label>
          from {field('noteThresholdFrom', 'setting-note-threshold-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-note-threshold-current"><Fig v={current?.noteThreshold} /></span>{' '}
        <label>
          Review threshold {field('reviewThreshold', 'setting-review-threshold', '0.00 (blank: none)')}
        </label>{' '}
        <label>
          from {field('reviewThresholdFrom', 'setting-review-threshold-from', 'yyyy-mm-dd (blank: today)')}
        </label>{' '}
        now <span data-testid="setting-review-threshold-current"><Fig v={current?.reviewThreshold} /></span>{' '}
        <label>
          Pot {field('pot', 'setting-pot', '0.00 (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-pot-current"><Fig v={current?.pot} /></span>{' '}
        <label>
          Parent sheet {field('parent', 'setting-parent', 'sheet id (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-parent-current"><Fig v={current?.parent} /></span>{' '}
        <label>
          Grace days {field('graceDays', 'setting-grace-days', 'whole days (blank: off)')}
        </label>{' '}
        now <span data-testid="setting-grace-days-current"><Fig v={current?.graceDays} /></span>{' '}
        {GRADES.map((g) => {
          const key = `grace${g}` as const;
          return (
            <span key={g}>
              <label>
                Grace grade {g} (days) {field(key, `setting-grace-${g}`, 'whole days (blank: none)')}
              </label>{' '}
              <label>
                from {field(`grace${g}From`, `setting-grace-${g}-from`, 'yyyy-mm-dd (blank: today)')}
              </label>{' '}
              now <span data-testid={`setting-grace-${g}-current`}><Fig v={current?.[key]} /></span>{' '}
            </span>
          );
        })}
        <label>
          Entry date {field('entryDate', 'setting-entry-date', 'yyyy-mm-dd (blank: off, new claims dated today)')}
        </label>{' '}
        now <span data-testid="setting-entry-date-current"><Fig v={current?.entryDate} /></span>{' '}
        <label>
          Fiscal year starts in month {field('fiscalStartMonth', 'setting-fiscal-start-month', '1 to 12 (1: January)')}
        </label>{' '}
        now <span data-testid="setting-fiscal-start-month-current"><Fig v={current?.fiscalStartMonth} /></span>{' '}
        <label>
          Alert threshold {field('alertThreshold', 'setting-alert-threshold', '0.00 (blank: off)')}
        </label>{' '}
        now <span data-testid="setting-alert-threshold-current"><Fig v={current?.alertThreshold} /></span>{' '}
        <label>
          Escalate after (days) {field('escalateAfter', 'setting-escalate-after', 'whole days (blank: off)')}
        </label>{' '}
        now <span data-testid="setting-escalate-after-current"><Fig v={current?.escalateAfter} /></span>{' '}
        <label>
          Review SLA (days) {field('reviewSla', 'setting-review-sla', 'whole days (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-review-sla-current"><Fig v={current?.reviewSla} /></span>{' '}
        <label>
          Pending SLA (days) {field('pendingSla', 'setting-pending-sla', 'whole days (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-pending-sla-current"><Fig v={current?.pendingSla} /></span>{' '}
        <label>
          Max open claims per person {field('maxOpen', 'setting-max-open', 'whole number (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-max-open-current"><Fig v={current?.maxOpen} /></span>{' '}
        <label>
          Score mid {field('scoreMid', 'setting-score-mid', 'whole number (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-score-mid-current"><Fig v={current?.scoreMid} /></span>{' '}
        <label>
          Score high {field('scoreHigh', 'setting-score-high', 'whole number (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-score-high-current"><Fig v={current?.scoreHigh} /></span>{' '}
        <label>
          Score log {field('scoreLog', 'setting-score-log', 'on (blank: off)')}
        </label>{' '}
        now <span data-testid="setting-score-log-current">{current?.scoreLog ?? ''}</span>{' '}
        <label>
          Proof kinds {field('proofKinds', 'setting-proof-kinds', 'receipt, photo (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-proof-kinds-current">{current?.proofKinds ?? ''}</span>{' '}
        <label>
          Default grade {field('defaultGrade', 'setting-default-grade', `${GRADES.join(', ')} (blank: A)`)}
        </label>{' '}
        now <span data-testid="setting-default-grade-current">{current?.defaultGrade ?? ''}</span>{' '}
        <fieldset data-testid="settings-perms">
          <legend>Who may (roles, comma separated; blank: open, settle, void and close by clerk and steward, reassign and reopen by steward, today by anyone but a viewer)</legend>
          {PERM_ACTIONS.map((a) => (
            <span key={a}>
              <label>
                {a} {field(permKey(a), `setting-perm-${a}`, 'clerk,steward')}
              </label>{' '}
              now <span data-testid={`setting-perm-${a}-current`}><Fig v={current?.perms?.[a]} /></span>{' '}
            </span>
          ))}
        </fieldset>
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <p role="alert" data-testid="settings-error">
            Enter a clerk limit of 0.00 or more with up to two decimals (blank: no limit), each grade's clerk limit of 0.00 or more with up to two decimals (blank: the sheet's), a floor
            of 0.00 or more with up to two decimals, terms of a whole number of business days, grade terms of a whole number of business days or blank, and a late percent
            of 0.00 or more with up to two decimals, a policy date of yyyy-mm-dd (blank: the sheet's today), a rounding mode of half-up or half-even (blank: none), and a period numbering
            from-date of yyyy-mm-dd (blank: off), and a cap of 0.00 or more with up to two decimals (blank: none), and a proof threshold of 0.00 or more with up to two decimals (blank: none), each grade's proof threshold of 0.00 or more with up to two decimals (blank: none), a note threshold of 0.00 or more with up to two decimals (blank: none), a review threshold of 0.00 or more with up to two decimals (blank: none), grace days of a whole number of days (blank: off), an escalation gap of a whole number of days (blank: off), a review SLA of a whole number of days (blank: none), a maximum of open claims per person of a whole number (blank: none), proof kinds a comma separated list of receipt and photo (blank: none), each grade's grace days a whole number of days (blank: none), an entry date of yyyy-mm-dd (blank: off), a fiscal start month of 1 to 12, a parent sheet that has been loaded, is not this sheet and does not have this sheet as an ancestor (blank: none), and each permission a comma separated list of the roles clerk and steward (blank: the standing rule);
            each from-date a yyyy-mm-dd date (blank: the sheet's today).
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 8, Component: SheetSettings });
