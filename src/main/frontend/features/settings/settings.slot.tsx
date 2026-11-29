import { getPreview } from '../../api/preview';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { ratesKey } from '../rates/rates';
import {
  DEFAULT_FLOOR,
  DEFAULT_LATE_PCT,
  LATE_PCT,
  POLICY_DATE,
  PERIOD_NUMBERING_FROM,
  GRACE_DAYS,
  ESCALATE_AFTER,
  MAX_OPEN,
  SCORE_THRESHOLD,
  SCORE_LOG,
  REVIEW_SLA,
  FISCAL_START_MONTH,
  DEFAULT_FISCAL_START_MONTH,
  ENTRY_DATE,
  PARENT,
  ROUNDING,
  DEFAULT_TERMS,
  FLOOR,
  LIMIT,
  CAP,
  ALERT_THRESHOLD,
  POT,
  PROOF_THRESHOLD,
  NOTE_THRESHOLD,
  REVIEW_THRESHOLD,
  PERM,
  PROOF_KINDS,
  DEFAULT_GRADE,
  DATED_KEYS,
  ROLES,
  SETTING_KEYS,
  TERMS,
  GRADE_TERMS,
  rolesKey,
  delegationsKey,
  useDelegations,
  DELEGATE_DATE,
  type DelegationRow,
  settingsKey,
  useRoles,
  useSettings,
  type RoleRow,
  type Settings,
} from './settings';
import { useFigures } from '../locale/locale';

type Key = (typeof SETTING_KEYS)[number];
type Fields = Record<Key, string>;
const EMPTY: Fields = { 'clerk-limit': '', pot: '', cap: '', 'alert-threshold': '', 'proof-threshold': '', 'note-threshold': '', 'review-threshold': '', floor: '', terms: '', 'terms-A': '', 'terms-B': '', 'terms-C': '', 'grace-A': '', 'grace-B': '', 'grace-C': '', 'proof-threshold-A': '', 'proof-threshold-B': '', 'proof-threshold-C': '', 'clerk-limit-A': '', 'clerk-limit-B': '', 'clerk-limit-C': '', 'late-pct': '', rounding: '', 'policy-date': '', 'period-numbering-from': '', 'grace-days': '', 'escalate-after': '', 'max-open': '', 'review-sla': '', 'pending-sla': '', 'score-mid': '', 'score-high': '', 'score-log': '', 'entry-date': '', 'fiscal-start-month': '', parent: '', 'proof-kinds': '', 'default-grade': '', 'perm-open': '', 'perm-settle': '', 'perm-void': '', 'perm-reassign': '', 'perm-close': '', 'perm-reopen': '', 'perm-today': '' };
type DatedKey = (typeof DATED_KEYS)[number];
const isDated = (k: Key): k is DatedKey => (DATED_KEYS as readonly string[]).includes(k);
/** A from-date the form accepts: blank (the sheet's today) or a date YYYY-MM-DD. */
const FROM = /^(\d{4}-\d{2}-\d{2})?$/;
const NO_FROM: Record<DatedKey, string> = { 'clerk-limit': '', cap: '', 'proof-threshold': '', 'note-threshold': '', 'review-threshold': '', floor: '', terms: '', 'terms-A': '', 'terms-B': '', 'terms-C': '', 'grace-A': '', 'grace-B': '', 'grace-C': '', 'proof-threshold-A': '', 'proof-threshold-B': '', 'proof-threshold-C': '', 'clerk-limit-A': '', 'clerk-limit-B': '', 'clerk-limit-C': '', 'late-pct': '', rounding: '' };
const VALID: Record<Key, RegExp> = { 'clerk-limit': LIMIT, pot: POT, cap: CAP, 'alert-threshold': ALERT_THRESHOLD, 'proof-threshold': PROOF_THRESHOLD, 'note-threshold': NOTE_THRESHOLD, 'review-threshold': REVIEW_THRESHOLD, floor: FLOOR, terms: TERMS, 'terms-A': GRADE_TERMS, 'terms-B': GRADE_TERMS, 'terms-C': GRADE_TERMS, 'grace-A': GRADE_TERMS, 'grace-B': GRADE_TERMS, 'grace-C': GRADE_TERMS, 'proof-threshold-A': PROOF_THRESHOLD, 'proof-threshold-B': PROOF_THRESHOLD, 'proof-threshold-C': PROOF_THRESHOLD, 'clerk-limit-A': LIMIT, 'clerk-limit-B': LIMIT, 'clerk-limit-C': LIMIT, 'late-pct': LATE_PCT, rounding: ROUNDING, 'policy-date': POLICY_DATE, 'period-numbering-from': PERIOD_NUMBERING_FROM, 'grace-days': GRACE_DAYS, 'escalate-after': ESCALATE_AFTER, 'max-open': MAX_OPEN, 'review-sla': REVIEW_SLA, 'pending-sla': REVIEW_SLA, 'score-mid': SCORE_THRESHOLD, 'score-high': SCORE_THRESHOLD, 'score-log': SCORE_LOG, 'entry-date': ENTRY_DATE, 'fiscal-start-month': FISCAL_START_MONTH, parent: PARENT, 'proof-kinds': PROOF_KINDS, 'default-grade': DEFAULT_GRADE, 'perm-open': PERM, 'perm-settle': PERM, 'perm-void': PERM, 'perm-reassign': PERM, 'perm-close': PERM, 'perm-reopen': PERM, 'perm-today': PERM };
const DEFAULTS: Record<Key, string | null> = {
  'clerk-limit': null,
  pot: null,
  cap: null,
  'alert-threshold': null,
  'proof-threshold': null,
  'note-threshold': null,
  'review-threshold': null,
  floor: DEFAULT_FLOOR,
  terms: DEFAULT_TERMS,
  'terms-A': null,
  'terms-B': null,
  'terms-C': null,
  'grace-A': null,
  'grace-B': null,
  'grace-C': null,
  'proof-threshold-A': null,
  'proof-threshold-B': null,
  'proof-threshold-C': null,
  'clerk-limit-A': null,
  'clerk-limit-B': null,
  'clerk-limit-C': null,
  'late-pct': DEFAULT_LATE_PCT,
  rounding: null,
  'policy-date': null,
  'period-numbering-from': null,
  'grace-days': null,
  'escalate-after': null,
  'max-open': null,
  'review-sla': null,
  'pending-sla': null,
  'score-mid': null,
  'score-high': null,
  'score-log': null,
  'entry-date': null,
  'fiscal-start-month': DEFAULT_FISCAL_START_MONTH,
  parent: null,
  'proof-kinds': null,
  'default-grade': null,
  'perm-open': null,
  'perm-settle': null,
  'perm-void': null,
  'perm-reassign': null,
  'perm-close': null,
  'perm-reopen': null,
  'perm-today': null,
};

// The sheet's settings: the clerk limit (the largest due a clerk may settle; blank: no limit), the cap (the most a
// person's due-total comes to; blank: no cap), the pot (cut between each balanced pool's members by share; blank:
// none; not dated) and the floor (the
// least live due a claim has) and the terms (the days after its date by which a claim is due; a grade may have its own, fixed into a claim's due-by when it is created) and the late percent (charged on an overdue claim's
// figure for every full 30 days it is overdue) and the policy date (a claim dated before it
// rounds half up, on or after it half to even; blank: the sheet's today) and period numbering from (while the sheet's
// today is on or after it, a claim opened is numbered within its period; blank: off) and the grace days (when the
// sheet's today is changed, an open period whose to-date plus them is before it is closed; blank: off) and the entry
// date (while set, the default date of a new claim in place of the sheet's today; blank: off). Save saves the settings whose field was visited, each recorded even when unchanged; a setting that carries a figure is
// recorded from its from-date (blank: the sheet's today), and "now" shows its value in force on the sheet's today.
function SettingsPanel({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const settings = useSettings(sheet);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [froms, setFroms] = useState<Record<DatedKey, string>>(NO_FROM);
  const [touched, setTouched] = useState<Set<Key>>(new Set());
  const current = (k: Key) => settings.data?.values[k] ?? DEFAULTS[k];

  const touch = (k: Key) => setTouched((t) => (t.has(k) ? t : new Set(t).add(k)));

  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: async (changes: [Key, string, string][]) => {
      if (changes.some(([k, v, from]) => !VALID[k].test(v) || !FROM.test(from))) throw new Error('setting');
      let saved: Settings | undefined;
      for (const [k, v, from] of changes) {
        saved = await putJson<Settings>(`/api/sheets/${encodeURIComponent(sheet)}/settings/${k}`, {
          value: v === '' ? null : v,
          from: from === '' ? null : from,
        });
      }
      return { saved, parent: changes.some(([k]) => k === 'parent') };
    },
    onSuccess: async ({ saved, parent }, changes) => {
      // only the settings this save sent are cleared: a field visited while it was in flight stays to be saved next
      const sent = new Set(changes.map(([k]) => k));
      setFields((f) => ({ ...f, ...Object.fromEntries([...sent].map((k) => [k, EMPTY[k]])) }));
      setFroms((f) => ({ ...f, ...Object.fromEntries([...sent].filter((k) => k in NO_FROM).map((k) => [k, NO_FROM[k as DatedKey]])) }));
      setTouched((t) => new Set([...t].filter((k) => !sent.has(k))));
      // the last save answers with every setting as stored, so it is shown as is (no re-read that would leave the
      // sheet half-loaded just as the new value shows)
      // (a screen set to a preview date re-reads them, with it)
      if (saved && getPreview() === '') qc.setQueryData(settingsKey(sheet), saved);
      else await qc.invalidateQueries({ queryKey: settingsKey(sheet) });
      // a new parent brings the rates the sheet falls back on
      if (parent) await qc.invalidateQueries({ queryKey: ratesKey(sheet) });
    },
  });

  const field = (k: Key, label: string, placeholder: string) => (
    <>
      <label>
        {label}{' '}
        <input
          data-testid={`setting-${k}`}
          placeholder={placeholder}
          value={fields[k]}
          onFocus={() => touch(k)}
          onChange={(e) => {
            const value = e.target.value;
            setFields((f) => ({ ...f, [k]: value }));
            touch(k);
            save.reset();
          }}
        />
      </label>{' '}
      {isDated(k) && (
        <>
          <label>
            from{' '}
            <input
              data-testid={`setting-${k}-from`}
              placeholder="YYYY-MM-DD (blank: today)"
              value={froms[k]}
              onFocus={() => touch(k)}
              onChange={(e) => {
                const value = e.target.value;
                setFroms((f) => ({ ...f, [k]: value }));
                touch(k);
                save.reset();
              }}
            />
          </label>{' '}
        </>
      )}
      now: <span data-testid={`setting-${k}-current`}>{fig(current(k))}</span>{' '}
    </>
  );

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const changes = SETTING_KEYS.filter((k) => touched.has(k)).map((k): [Key, string, string] => [k, fields[k].trim(), isDated(k) ? froms[k].trim() : '']);
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(changes);
          });
        }}
      >
        {field('clerk-limit', 'Clerk limit', '0.00 (blank: no limit)')}
        {field('clerk-limit-A', 'Clerk limit grade A', "0.00 (blank: the sheet's)")}
        {field('clerk-limit-B', 'Clerk limit grade B', "0.00 (blank: the sheet's)")}
        {field('clerk-limit-C', 'Clerk limit grade C', "0.00 (blank: the sheet's)")}
        {field('pot', 'Pot', '0.00 (blank: none)')}
        {field('cap', 'Cap', '0.00 (blank: no cap)')}
        {field('alert-threshold', 'Alert threshold', '0.00 (blank: off)')}
        {field('proof-threshold', 'Proof threshold', '0.00 (blank: none)')}
        {field('proof-kinds', 'Proof kinds', 'receipt,photo (blank: none)')}
        {field('proof-threshold-A', 'Proof threshold grade A', "0.00 (blank: the sheet's)")}
        {field('proof-threshold-B', 'Proof threshold grade B', "0.00 (blank: the sheet's)")}
        {field('proof-threshold-C', 'Proof threshold grade C', "0.00 (blank: the sheet's)")}
        {field('note-threshold', 'Note threshold', '0.00 (blank: none)')}
        {field('review-threshold', 'Review threshold', '0.00 (blank: none)')}
        {field('floor', 'Floor', '0.00')}
        {field('terms', 'Terms (days)', '14')}
        {field('terms-A', 'Terms grade A (days)', 'blank: sheet terms')}
        {field('terms-B', 'Terms grade B (days)', 'blank: sheet terms')}
        {field('terms-C', 'Terms grade C (days)', 'blank: sheet terms')}
        {field('grace-A', 'Grace grade A (days)', 'blank: none')}
        {field('grace-B', 'Grace grade B (days)', 'blank: none')}
        {field('grace-C', 'Grace grade C (days)', 'blank: none')}
        {field('late-pct', 'Late percent', '0.00')}
        {field('rounding', 'Rounding mode', 'half-up or half-even (blank: by the policy date)')}
        {field('policy-date', 'Policy date', 'YYYY-MM-DD (blank: today)')}
        {field('period-numbering-from', 'Period numbering from', 'YYYY-MM-DD (blank: off)')}
        {field('grace-days', 'Grace days', 'days (blank: off)')}
        {field('escalate-after', 'Escalate after (days)', 'days since the last reminder (blank: off)')}
        {field('max-open', 'Max open claims', 'per person (blank: none)')}
        {field('review-sla', 'Review SLA (days)', 'days a claim may stay in review (blank: none)')}
        {field('pending-sla', 'Pending SLA (days)', 'days a claim may stay pending approval (blank: none)')}
        {field('score-mid', 'Score mid threshold', 'whole number (blank: no band)')}
        {field('score-high', 'Score high threshold', 'whole number (blank: no band)')}
        {field('score-log', 'Score log', 'on (blank: off)')}
        {field('entry-date', 'Entry date', 'YYYY-MM-DD (blank: off, new claims dated today)')}
        {field('fiscal-start-month', 'Fiscal year start month', '1 to 12')}
        {field('parent', 'Parent sheet', 'sheet id (blank: none)')}
        {field('default-grade', 'Default grade', 'a grade of the sheet (blank: A)')}
        <fieldset>
          <legend>Permissions (roles, comma separated; blank: open, settle, void and close by clerk and steward, reassign and reopen by steward)</legend>
          {field('perm-open', 'Open', 'clerk,steward')}
          {field('perm-settle', 'Settle', 'clerk,steward')}
          {field('perm-void', 'Void', 'clerk,steward')}
          {field('perm-reassign', 'Reassign', 'steward')}
          {field('perm-close', 'Close period', 'clerk,steward')}
          {field('perm-reopen', 'Reopen period', 'steward')}
          {field('perm-today', 'Change today', 'clerk,steward')}
        </fieldset>
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <span data-testid="settings-error" role="alert">
            {' '}Enter a clerk limit with up to two decimals (blank: no limit), a grade's clerk limit with up to two decimals (blank: the sheet's), a pot with up to two decimals (blank: none), a cap with up to two decimals (blank: no cap), an alert threshold with up to two decimals (blank: off), a proof threshold with up to two decimals (blank: none), a grade's proof threshold with up to two decimals (blank: the sheet's), proof kinds as kinds (receipt, photo) separated by commas (blank: none), a note threshold with up to two decimals (blank: none), a floor with up to two decimals, terms as a whole number of days, a grade's terms as a whole number of days (blank: the sheet's terms), a grade's grace as a whole number of days (blank: none), a late percent with up to two decimals, a rounding mode as half-up or half-even (blank: by the policy date), a policy date as YYYY-MM-DD (blank: today), a period-numbering-from date as YYYY-MM-DD (blank: off), grace days as a whole number of days (blank: off), an entry date as YYYY-MM-DD (blank: off), a fiscal year start month from 1 to 12, a default grade as one of the sheet's grades (blank: A), a parent sheet that has been loaded and is neither this sheet nor one under it (blank: none), each permission as roles (clerk, steward) separated by commas (blank: the standing rule), and any from-date as YYYY-MM-DD (blank: today).
          </span>
        )}
      </form>
    </section>
  );
}

// The roles the sheet gives user names (any name not listed is a clerk; a viewer sees everything and changes nothing), and a form that assigns one.
function RolesPanel({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const roles = useRoles(sheet);
  const [user, setUser] = useState('');
  const [role, setRole] = useState('');

  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (body: { user: string; role: string }) => {
      if (body.user === '' || !(ROLES as readonly string[]).includes(body.role)) return Promise.reject(new Error('role'));
      return putJson<RoleRow>(`/api/sheets/${encodeURIComponent(sheet)}/roles`, body);
    },
    onSuccess: async () => {
      setUser('');
      setRole('');
      await qc.invalidateQueries({ queryKey: rolesKey(sheet) });
    },
  });

  return (
    <section data-testid="roles">
      <h2>Roles</h2>
      <p>Anyone not listed is a clerk.</p>
      <table>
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
      <form
        data-testid="role-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync({ user: user.trim(), role: role.trim() });
          });
        }}
      >
        <label>
          User{' '}
          <input
            data-testid="role-form-user"
            value={user}
            onChange={(e) => {
              setUser(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Role{' '}
          <input
            data-testid="role-form-role"
            list="role-options"
            placeholder="clerk, steward, viewer or restricted"
            value={role}
            onChange={(e) => {
              setRole(e.target.value);
              save.reset();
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
        {save.isError && (
          <span data-testid="role-form-error" role="alert">
            {' '}Enter a user name and a role: clerk, steward, viewer or restricted (a viewer sees everything and changes nothing; a restricted user sees only the people of their crews).
          </span>
        )}
      </form>
    </section>
  );
}

// The steward role delegated to user names: while the sheet's today is from the from-date to the to-date (inclusive),
// the user acts as a steward. Only a steward may delegate; a to-date before the from-date is refused.
function DelegationPanel({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const delegations = useDelegations(sheet);
  const [user, setUser] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (body: { user: string; from: string; to: string }) => {
      if (body.user === '' || !DELEGATE_DATE.test(body.from) || !DELEGATE_DATE.test(body.to)) return Promise.reject(new Error('delegate'));
      if (body.from !== '' && body.to !== '' && body.to < body.from) return Promise.reject(new Error('delegate'));
      return postJson<DelegationRow>(`/api/sheets/${encodeURIComponent(sheet)}/delegations`, {
        user: body.user,
        from: body.from === '' ? null : body.from,
        to: body.to === '' ? null : body.to,
      });
    },
    onSuccess: async () => {
      setUser('');
      setFrom('');
      setTo('');
      await qc.invalidateQueries({ queryKey: delegationsKey(sheet) });
    },
  });

  const input = (testid: string, label: string, value: string, set: (v: string) => void, placeholder?: string) => (
    <>
      <label>
        {label}{' '}
        <input
          data-testid={testid}
          placeholder={placeholder}
          value={value}
          onChange={(e) => {
            set(e.target.value);
            save.reset();
          }}
        />
      </label>{' '}
    </>
  );

  return (
    <section data-testid="delegations">
      <h2>Delegations</h2>
      <ul>
        {(delegations.data ?? []).map((d) => (
          <li key={d.id} data-testid="delegate-line">
            <span data-testid="delegate-line-user">{d.user}</span> acts for{' '}
            <span data-testid="delegate-line-by">{d.by}</span> from{' '}
            <span data-testid="delegate-line-from">{d.from}</span> to{' '}
            <span data-testid="delegate-line-to">{d.to}</span>
          </li>
        ))}
      </ul>
      <form
        data-testid="delegate-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync({ user: user.trim(), from: from.trim(), to: to.trim() });
          });
        }}
      >
        {input('delegate-user', 'User', user, setUser)}
        {input('delegate-from', 'From', from, setFrom, 'YYYY-MM-DD (blank: today)')}
        {input('delegate-to', 'To', to, setTo, 'YYYY-MM-DD (blank: today)')}
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate steward role
        </button>
        {save.isError && (
          <span data-testid="delegate-error" role="alert">
            {' '}Only a steward may delegate; enter a user name and a from-date and to-date as YYYY-MM-DD (blank: today), the to-date not before the from-date.
          </span>
        )}
      </form>
    </section>
  );
}

export const contributions = [
  HomePage.fill({ order: 6, Component: SettingsPanel }),
  HomePage.fill({ order: 7, Component: RolesPanel }),
  HomePage.fill({ order: 7.5, Component: DelegationPanel }),
];
