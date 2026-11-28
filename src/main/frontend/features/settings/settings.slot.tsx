import { useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, putJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { sheetInfoKey, useSheetInfo } from '../sheet/sheet';
import { poolsKey } from '../pools/pools';
import { ratesKey } from '../rates/rates';
import type { SheetInfo } from '../sheet/sheet';
import { useFig } from '../locale/locale';

// The sheet's settings: its clerk limit (two decimals; blank: no limit) — a clerk can settle a claim
// only when its due is at or below it — and its floor (two decimals) — a claim's live due is at
// least it — its terms (whole days; the terms of a grade without its own) and its late percent
// (two decimals; an overdue claim's due gains it of its figure for every full 30 days overdue) and its
// policy date (yyyy-mm-dd; blank: the sheet's today — a claim dated before it rounds its live figures
// half up, one dated on or after it half to even) and its period numbering from-date (yyyy-mm-dd; blank:
// off — while the sheet's today is on or after it, a claim opened is numbered within its period, <period>-<n>,
// or X-<n> in no period). Saving saves each setting whose field was visited since the last save, each its own
// change. Its cap (two decimals; blank: none): a person's due-total plus cut total is at most it, the rest their excess.

// A grade (A, B or C) may have its own terms (whole days; blank: the sheet's terms). A claim's due-by is
// fixed when it is created: its date plus the terms of its person's grade on that date.

// Settings that carry a figure (the clerk limit, the floor, the terms — the sheet's and each grade's —, the
// late percent and the cap) are dated: each is saved from a from-date (yyyy-mm-dd; blank: the sheet's today),
// keeping the values already recorded. A claim's floor, late percent and terms are those in force on its date;
// the clerk limit and the cap those in force on the sheet's today. Each "now" shows the value in force on the
// sheet's today.

// A grade (A, B or C) may have its own clerk limit (two decimals; blank: none — the sheet's), dated too: for a
// claim, the limit in force is its person's grade's own on the claim's date when set, else the sheet's.

// The proof threshold (two decimals; blank: none) is dated too, in force on a claim's date: a claim whose due is
// above it cannot be settled or approved while its proofs count is 0.

// The note threshold (two decimals; blank: none) is dated too, in force on a claim's date: a claim whose due is
// above it cannot be opened (alone or in bulk) while its note is empty.

// The review threshold (two decimals; blank: none) is dated too, in force on a claim's date: a claim whose due is
// above it goes to REVIEW when opened (no number yet, counted in no total) until a steward reviews it (then OPEN).

// The permission matrix: for each of open, settle, void, reassign, close, reopen and today (changing the sheet's today), the roles that may do it
// (a comma separated list of roles: clerk, steward; not dated). Blank keeps the standing rule: open, settle,
// void and close by clerk and steward; reassign and reopen by steward.

// The entry date (yyyy-mm-dd; blank: off; not dated): while it is set, it is the default date of a new claim
// wherever the sheet's today was — the claim form, the quick-add bar, a pasted line with a blank date and a
// correction.

// Grace for a grade (grace-<grade>: a whole number of days; blank: none; dated like the floor): a claim whose
// person's grade on its date has a grace in force on that date is overdue only once its due-by plus the grace
// is before the sheet's today, and its late charge's 30-day boundaries count from there. Its due-by shown is unchanged.

// Grace days (a whole number of days; blank: off; not dated): when the sheet's today is changed, every open
// period whose to-date plus the grace days is before the new today is closed.

// The escalation gap (a whole number of days; blank: off; not dated): reminding a claim whose previous
// reminder was at least that many days before the sheet's today escalates it (ESCALATE), once per claim ever.

// The review SLA (a whole number of days; blank: none; not dated): a REVIEW claim whose review day (the
// sheet's today when it went to REVIEW) plus that many days is before the sheet's today is review-late.

// The pending SLA (a whole number of days; blank: none; not dated): a PENDING claim whose pending day (the
// sheet's today when it last went to PENDING) plus that many days is before the sheet's today is pending-late.

// The pot (two decimals; blank: none; not dated): each member of a balanced pool shows their cut of it.

// The alert threshold (two decimals; blank: off; not dated): after a change's rollup lines, each person whose
// due-total went from at or below it (or no due-total) to above it is recorded once (ALERT), in list order.

// The proof kinds (a comma separated list of receipt and photo; blank: none; not dated): while set, a claim
// whose due is above the proof threshold cannot be settled or approved until it has a proof of each kind listed.

// The fiscal year start month (a whole number, 1 to 12; 1 unless set; not dated): a fiscal year runs from
// the first day of that month for twelve months, named FY<yyyy> by the calendar year its first day falls in.

// The policy settings (the rounding mode, the floor, the cap, the terms, the late percent and the clerk limit)
// are versioned together: every change to one of them is a new policy version, numbered from 1 in the order
// made. The screen shows the current version number; each claim the version in force on its date (the number
// of versions whose from-date is on or before it). The cap and the clerk limit are those in force on a claim's
// date: a person's cap the one on the date of their latest claim that counts, a claim's clerk limit the one on its own.

// The rounding mode (half-up or half-even; blank: none; dated like the floor): a claim whose date has one in
// force rounds every live figure by it; with none in force, by the policy date.

// The default grade (A, B or C; blank: none — A; not dated): the grade a person added by the quick-add bar
// gets, and that of an import line with a blank grade. Changing it changes no one.

// The parent sheet (a sheet id; blank: none; not dated): a grade with no rate in force on a date on this sheet
// takes the parent's then, else the parent's parent's, up to three sheets up. It must be a sheet that has been
// loaded, not this sheet, and not one that has this sheet as an ancestor.

const GRADES = ['A', 'B', 'C'] as const;
const PERM_ACTIONS = ['open', 'settle', 'void', 'reassign', 'close', 'reopen', 'today'] as const;
type PermKey = `perm-${(typeof PERM_ACTIONS)[number]}`;
const PERM_KEYS = PERM_ACTIONS.map((a) => `perm-${a}` as PermKey);
type Key = PermKey | 'clerk-limit' | 'clerk-limit-A' | 'clerk-limit-B' | 'clerk-limit-C' | 'floor' | 'terms' | 'terms-A' | 'terms-B' | 'terms-C' | 'grace-A' | 'grace-B' | 'grace-C' | 'late-pct' | 'policy-date' | 'period-numbering-from' | 'cap' | 'proof-threshold' | 'proof-threshold-A' | 'proof-threshold-B' | 'proof-threshold-C' | 'note-threshold' | 'review-threshold' | 'grace-days' | 'escalate-after' | 'review-sla' | 'pending-sla' | 'max-open' | 'entry-date' | 'pot' | 'alert-threshold' | 'proof-kinds' | 'parent' | 'fiscal-start-month' | 'rounding' | 'default-grade' | 'score-mid' | 'score-high' | 'score-log';
const KEYS: Key[] = ['clerk-limit', 'clerk-limit-A', 'clerk-limit-B', 'clerk-limit-C', 'floor', 'terms', 'terms-A', 'terms-B', 'terms-C', 'grace-A', 'grace-B', 'grace-C', 'late-pct', 'policy-date', 'period-numbering-from', 'cap', 'proof-threshold', 'proof-threshold-A', 'proof-threshold-B', 'proof-threshold-C', 'note-threshold', 'review-threshold', 'grace-days', 'escalate-after', 'review-sla', 'pending-sla', 'max-open', 'entry-date', 'pot', 'alert-threshold', 'proof-kinds', 'parent', 'fiscal-start-month', 'rounding', 'default-grade', 'score-mid', 'score-high', 'score-log', ...PERM_KEYS];
const EMPTY: Record<Key, string> = { ...(Object.fromEntries(PERM_KEYS.map((k) => [k, ''])) as Record<PermKey, string>), 'clerk-limit': '', 'clerk-limit-A': '', 'clerk-limit-B': '', 'clerk-limit-C': '', floor: '', terms: '', 'terms-A': '', 'terms-B': '', 'terms-C': '', 'grace-A': '', 'grace-B': '', 'grace-C': '', 'late-pct': '', 'policy-date': '', 'period-numbering-from': '', cap: '', 'proof-threshold': '', 'proof-threshold-A': '', 'proof-threshold-B': '', 'proof-threshold-C': '', 'note-threshold': '', 'review-threshold': '', 'grace-days': '', 'escalate-after': '', 'review-sla': '', 'pending-sla': '', 'max-open': '', 'entry-date': '', pot: '', 'alert-threshold': '', 'proof-kinds': '', parent: '', 'fiscal-start-month': '', rounding: '', 'default-grade': '', 'score-mid': '', 'score-high': '', 'score-log': '' };
/** The settings saved from a from-date; the policy date, the period numbering from-date and the permission matrix are not dated. */
const DATED = new Set<Key>(['clerk-limit', 'clerk-limit-A', 'clerk-limit-B', 'clerk-limit-C', 'floor', 'terms', 'terms-A', 'terms-B', 'terms-C', 'grace-A', 'grace-B', 'grace-C', 'late-pct', 'cap', 'proof-threshold', 'proof-threshold-A', 'proof-threshold-B', 'proof-threshold-C', 'note-threshold', 'review-threshold', 'rounding']);
type Change = { key: Key; value: string; from?: string };

function Settings() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <SettingsPanel key={sheet} />;
}

function SettingsPanel() {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const info = useSheetInfo();
  const queryClient = useQueryClient();
  const [values, setValues] = useState<Record<Key, string>>(EMPTY);
  const [froms, setFroms] = useState<Record<Key, string>>(EMPTY);
  const [touched, setTouched] = useState<Set<Key>>(new Set());
  const valuesRef = useRef(values);
  valuesRef.current = values;
  const fromsRef = useRef(froms);
  fromsRef.current = froms;

  const save = useMutation({
    mutationFn: async (changes: Change[]) => {
      try {
        for (const { key, value, from } of changes) {
          await putJson<SheetInfo>(`/api/sheets/${encodeURIComponent(sheet)}/settings/${key}`, { value, from, by: user });
        }
      } finally {
        // the parent sheet moves the rates inherited; refetched alongside, not waited on
        void queryClient.invalidateQueries({ queryKey: ratesKey(sheet) });
        await queryClient.invalidateQueries({ queryKey: sheetInfoKey(sheet) });
        await queryClient.invalidateQueries({ queryKey: poolsKey(sheet) });
      }
    },
    onSuccess: (_, changes) => {
      // clear only the fields that were saved and are unchanged since: a field typed into while
      // the save ran keeps its value (and stays touched) for the next save
      const saved = (k: Key, vs: Record<Key, string>, fs: Record<Key, string>) => {
        const c = changes.find((x) => x.key === k);
        return c !== undefined && vs[k].trim() === c.value && (c.from === undefined || fs[k].trim() === c.from);
      };
      const cleared = new Set(KEYS.filter((k) => saved(k, valuesRef.current, fromsRef.current)));
      setValues((vs) => ({ ...vs, ...Object.fromEntries([...cleared].map((k) => [k, ''])) }));
      setFroms((fs) => ({ ...fs, ...Object.fromEntries([...cleared].map((k) => [k, ''])) }));
      setTouched((ts) => new Set([...ts].filter((k) => !cleared.has(k))));
    },
  });
  const submitSave = useSubmitOnce(save);

  if (!user || !sheet) return null;

  const touch = (key: Key) => {
    if (!touched.has(key)) setTouched(new Set(touched).add(key));
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave(
      KEYS.filter((k) => touched.has(k)).map((k): Change => ({ key: k, value: values[k].trim(), ...(DATED.has(k) ? { from: froms[k].trim() } : {}) })),
    );
  };

  const field = (key: Key, placeholder: string, inputMode: 'decimal' | 'numeric' | 'text' = 'decimal') => (
    <input
      data-testid={`setting-${key}`}
      placeholder={placeholder}
      inputMode={inputMode}
      value={values[key]}
      onFocus={() => touch(key)}
      onChange={(e) => {
        setValues({ ...values, [key]: e.target.value });
        touch(key);
        save.reset();
      }}
    />
  );

  // a dated setting's from-date (blank: the sheet's today)
  const from = (key: Key) => (
    <input
      data-testid={`setting-${key}-from`}
      placeholder="from yyyy-mm-dd (blank: today)"
      inputMode="text"
      value={froms[key]}
      onChange={(e) => {
        setFroms({ ...froms, [key]: e.target.value });
        save.reset();
      }}
    />
  );

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <p>
        Policy version <strong data-testid="policy-version">{info.data?.id === sheet ? (info.data.policyVersion ?? '') : ''}</strong>
      </p>
      <PolicyVersions sheet={sheet} />
      <form onSubmit={submit} data-testid="settings-form">
        <label>
          Clerk limit {field('clerk-limit', 'Amount (blank: no limit)')}
         {from('clerk-limit')}</label>{' '}
        now <span data-testid="setting-clerk-limit-current">{fig(info.data?.clerkLimit ?? '')}</span>{' '}
        {GRADES.map((g) => (
          <span key={`clerk-limit-${g}`}>
            <label>
              Clerk limit for grade {g} {field(`clerk-limit-${g}`, 'Amount (blank: sheet limit)')} {from(`clerk-limit-${g}`)}
            </label>{' '}
            now <span data-testid={`setting-clerk-limit-${g}-current`}>{fig(info.data?.gradeClerkLimit?.[g] ?? '')}</span>{' '}
          </span>
        ))}
        <label>
          Floor {field('floor', 'Amount')}
         {from('floor')}</label>{' '}
        now <span data-testid="setting-floor-current">{fig(info.data?.floor ?? '')}</span>{' '}
        <label>
          Terms (days) {field('terms', 'Days', 'numeric')}
         {from('terms')}</label>{' '}
        now <span data-testid="setting-terms-current">{fig(info.data?.terms ?? '')}</span>{' '}
        {GRADES.map((g) => (
          <span key={g}>
            <label>
              Terms for grade {g} {field(`terms-${g}`, 'Days (blank: sheet terms)', 'numeric')} {from(`terms-${g}`)}
            </label>{' '}
            now <span data-testid={`setting-terms-${g}-current`}>{info.data?.gradeTerms?.[g] ?? ''}</span>{' '}
          </span>
        ))}
        {GRADES.map((g) => (
          <span key={`grace-${g}`}>
            <label>
              Grace for grade {g} {field(`grace-${g}`, 'Days (blank: none)', 'numeric')} {from(`grace-${g}`)}
            </label>{' '}
            now <span data-testid={`setting-grace-${g}-current`}>{info.data?.gradeGrace?.[g] ?? ''}</span>{' '}
          </span>
        ))}
        <label>
          Late % {field('late-pct', 'Percent')}
         {from('late-pct')}</label>{' '}
        now <span data-testid="setting-late-pct-current">{fig(info.data?.latePct ?? '')}</span>{' '}
        <label>
          Policy date {field('policy-date', 'yyyy-mm-dd (blank: today)', 'text')}
        </label>{' '}
        now <span data-testid="setting-policy-date-current">{fig(info.data?.policyDate ?? '')}</span>{' '}
        <label>
          Rounding {field('rounding', 'half-up or half-even (blank: none)', 'text')}
         {from('rounding')}</label>{' '}
        now <span data-testid="setting-rounding-current">{fig(info.data?.rounding ?? '')}</span>{' '}
        <label>
          Period numbering from {field('period-numbering-from', 'yyyy-mm-dd (blank: off)', 'text')}
        </label>{' '}
        now <span data-testid="setting-period-numbering-from-current">{fig(info.data?.periodNumberingFrom ?? '')}</span>{' '}
        <label>
          Cap {field('cap', 'Amount (blank: no cap)')}
         {from('cap')}</label>{' '}
        now <span data-testid="setting-cap-current">{fig(info.data?.cap ?? '')}</span>{' '}
        <label>
          Proof threshold {field('proof-threshold', 'Amount (blank: none)')}
         {from('proof-threshold')}</label>{' '}
        now <span data-testid="setting-proof-threshold-current">{fig(info.data?.proofThreshold ?? '')}</span>{' '}
        {GRADES.map((g) => (
          <span key={`proof-threshold-${g}`}>
            <label>
              Proof threshold for grade {g} {field(`proof-threshold-${g}`, 'Amount (blank: sheet threshold)')} {from(`proof-threshold-${g}`)}
            </label>{' '}
            now <span data-testid={`setting-proof-threshold-${g}-current`}>{fig(info.data?.gradeProofThreshold?.[g] ?? '')}</span>{' '}
          </span>
        ))}
        <label>
          Note threshold {field('note-threshold', 'Amount (blank: none)')}
         {from('note-threshold')}</label>{' '}
        now <span data-testid="setting-note-threshold-current">{fig(info.data?.noteThreshold ?? '')}</span>{' '}
        <label>
          Review threshold {field('review-threshold', 'Amount (blank: none)')}
         {from('review-threshold')}</label>{' '}
        now <span data-testid="setting-review-threshold-current">{fig(info.data?.reviewThreshold ?? '')}</span>{' '}
        <label>
          Grace days {field('grace-days', 'Days (blank: off)', 'numeric')}
        </label>{' '}
        now <span data-testid="setting-grace-days-current">{fig(info.data?.graceDays ?? '')}</span>{' '}
        <label>
          Escalate after {field('escalate-after', 'Days (blank: off)', 'numeric')}
        </label>{' '}
        now <span data-testid="setting-escalate-after-current">{fig(info.data?.escalateAfter ?? '')}</span>{' '}
        <label>
          Review SLA {field('review-sla', 'Days (blank: none)', 'numeric')}
        </label>{' '}
        now <span data-testid="setting-review-sla-current">{fig(info.data?.reviewSla ?? '')}</span>{' '}
        <label>
          Pending SLA {field('pending-sla', 'Days (blank: none)', 'numeric')}
        </label>{' '}
        now <span data-testid="setting-pending-sla-current">{fig(info.data?.pendingSla ?? '')}</span>{' '}
        <label>
          Max open claims per person {field('max-open', 'Number (blank: none)', 'numeric')}
        </label>{' '}
        now <span data-testid="setting-max-open-current">{fig(info.data?.maxOpen ?? '')}</span>{' '}
        <label>
          Entry date {field('entry-date', 'yyyy-mm-dd (blank: off)', 'text')}
        </label>{' '}
        now <span data-testid="setting-entry-date-current">{fig(info.data?.entryDate ?? '')}</span>{' '}
        <label>
          Pot {field('pot', 'Amount (blank: none)')}
        </label>{' '}
        now <span data-testid="setting-pot-current">{fig(info.data?.pot ?? '')}</span>{' '}
        <label>
          Alert threshold {field('alert-threshold', 'Amount (blank: off)')}
        </label>{' '}
        now <span data-testid="setting-alert-threshold-current">{fig(info.data?.alertThreshold ?? '')}</span>{' '}
        <label>
          Proof kinds {field('proof-kinds', 'receipt, photo (blank: none)', 'text')}
        </label>{' '}
        now <span data-testid="setting-proof-kinds-current">{info.data?.proofKinds ?? ''}</span>{' '}
        <label>
          Parent sheet {field('parent', 'Sheet id (blank: none)', 'text')}
        </label>{' '}
        now <span data-testid="setting-parent-current">{fig(info.data?.parent ?? '')}</span>{' '}
        <label>
          Fiscal year start month {field('fiscal-start-month', 'Month 1 to 12', 'numeric')}
        </label>{' '}
        now <span data-testid="setting-fiscal-start-month-current">{fig(info.data?.fiscalStartMonth ?? '')}</span>{' '}
        <label>
          Default grade {field('default-grade', 'A, B or C (blank: A)', 'text')}
        </label>{' '}
        now <span data-testid="setting-default-grade-current">{info.data?.defaultGrade ?? ''}</span>{' '}
        <label>
          Score mid threshold {field('score-mid', 'Whole number (blank: none)', 'text')}
        </label>{' '}
        now <span data-testid="setting-score-mid-current">{fig(info.data?.scoreMid ?? '')}</span>{' '}
        <label>
          Score high threshold {field('score-high', 'Whole number (blank: none)', 'text')}
        </label>{' '}
        now <span data-testid="setting-score-high-current">{fig(info.data?.scoreHigh ?? '')}</span>{' '}
        <label>
          Score log {field('score-log', 'on (blank: off)', 'text')}
        </label>{' '}
        now <span data-testid="setting-score-log-current">{info.data?.scoreLog ?? ''}</span>{' '}
        <fieldset data-testid="permission-matrix">
          <legend>Permission matrix (roles, comma separated; blank: standing rule)</legend>
          {PERM_ACTIONS.map((a) => (
            <span key={a}>
              <label>
                {a} {field(`perm-${a}`, 'clerk,steward (blank: standing rule)', 'text')}
              </label>{' '}
              now <span data-testid={`setting-perm-${a}-current`}>{info.data?.perms?.[a] ?? ''}</span>{' '}
            </span>
          ))}
        </fieldset>
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <span data-testid="settings-error">
            Enter a clerk limit of 0.00 or more (up to two decimals), or blank for no limit (for a grade, blank for the sheet's), and a floor of
            0.00 or more (up to two decimals), terms of 0 to 36500 whole days (for a grade, or blank for the sheet's terms), grace for a grade of 0 to 36500 whole days, or blank for none, a late percent of 0.00 or more (up to two decimals), and a policy date (yyyy-mm-dd) or blank for the sheet's today, and a period numbering from-date (yyyy-mm-dd) or blank for off, and a cap of 0.00 or more (up to two decimals), or blank for no cap, and a proof threshold of 0.00 or more (up to two decimals), or blank for none (for a grade, blank for the sheet's), a note threshold of 0.00 or more (up to two decimals), or blank for none, a review threshold of 0.00 or more (up to two decimals), or blank for none, grace days of 0 to 36500 whole days, or blank for off, an escalation gap of 0 to 36500 whole days, or blank for off, an entry date (yyyy-mm-dd) or blank for off, a pot of 0.00 or more (up to two decimals), or blank for none, an alert threshold of 0.00 or more (up to two decimals), or blank for off, proof kinds as a comma separated list of receipt and photo, or blank for none, a parent sheet that has been loaded, is not this sheet and does not have this sheet as an ancestor, or blank for none, a fiscal year start month of 1 to 12, a rounding mode of half-up or half-even, or blank for none, a default grade of A, B or C, or blank for A, score thresholds as whole numbers, or blank for none, a score log of on, or blank for off; a from-date (yyyy-mm-dd) or blank for the sheet's today; and for each permission a comma separated list of roles (clerk, steward), or blank for its standing rule.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7, Component: Settings });

/** A policy version as the server lists it: from null is in force from the start. */
type PolicyVersionLine = { version: number; from: string | null; key: string; value: string | null; claims: number };

/**
 * The sheet's policy versions, shown on demand: one line per version, oldest first, as
 * <version> <from or start> <key>=<value> <count of claims whose policy version it is>. Each press of
 * Show re-reads them from the store.
 */
function PolicyVersions({ sheet }: { sheet: string }) {
  const [press, setPress] = useState(0);
  const versions = useQuery({
    queryKey: ['sheet', sheet, 'policy-versions', press],
    queryFn: () => getJson<PolicyVersionLine[]>(`/api/sheets/${encodeURIComponent(sheet)}/policy-versions`),
    enabled: sheet !== '' && press > 0,
  });
  return (
    <div data-testid="policy-versions">
      <button type="button" data-testid="policy-show" onClick={() => setPress((n) => n + 1)}>
        Show policy versions
      </button>
      {press > 0 && versions.data && (
        <ul>
          {versions.data.map((v) => (
            <li key={v.version} data-testid="policy-line">
              {`${v.version} ${v.from ?? 'start'} ${v.key}=${v.value ?? ''} ${v.claims}`}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
