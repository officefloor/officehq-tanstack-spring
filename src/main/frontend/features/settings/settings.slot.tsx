import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import {
  DEFAULT_FLOOR,
  DEFAULT_LATE_PCT,
  LATE_PCT,
  POLICY_DATE,
  PERIOD_NUMBERING_FROM,
  DEFAULT_TERMS,
  FLOOR,
  LIMIT,
  CAP,
  ROLES,
  SETTING_KEYS,
  TERMS,
  GRADE_TERMS,
  rolesKey,
  settingsKey,
  useRoles,
  useSettings,
  type RoleRow,
  type Settings,
} from './settings';

type Key = (typeof SETTING_KEYS)[number];
type Fields = Record<Key, string>;
const EMPTY: Fields = { 'clerk-limit': '', cap: '', floor: '', terms: '', 'terms-A': '', 'terms-B': '', 'terms-C': '', 'late-pct': '', 'policy-date': '', 'period-numbering-from': '' };
const VALID: Record<Key, RegExp> = { 'clerk-limit': LIMIT, cap: CAP, floor: FLOOR, terms: TERMS, 'terms-A': GRADE_TERMS, 'terms-B': GRADE_TERMS, 'terms-C': GRADE_TERMS, 'late-pct': LATE_PCT, 'policy-date': POLICY_DATE, 'period-numbering-from': PERIOD_NUMBERING_FROM };
const DEFAULTS: Record<Key, string | null> = {
  'clerk-limit': null,
  cap: null,
  floor: DEFAULT_FLOOR,
  terms: DEFAULT_TERMS,
  'terms-A': null,
  'terms-B': null,
  'terms-C': null,
  'late-pct': DEFAULT_LATE_PCT,
  'policy-date': null,
  'period-numbering-from': null,
};

// The sheet's settings: the clerk limit (the largest due a clerk may settle; blank: no limit), the cap (the most a
// person's due-total comes to; blank: no cap) and the floor (the
// least live due a claim has) and the terms (the days after its date by which a claim is due; a grade may have its own, fixed into a claim's due-by when it is created) and the late percent (charged on an overdue claim's
// figure for every full 30 days it is overdue) and the policy date (a claim dated before it
// rounds half up, on or after it half to even; blank: the sheet's today) and period numbering from (while the sheet's
// today is on or after it, a claim opened is numbered within its period; blank: off). Save saves the settings whose field was visited, each recorded even when unchanged.
function SettingsPanel({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const settings = useSettings(sheet);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [touched, setTouched] = useState<Set<Key>>(new Set());
  const current = (k: Key) => settings.data?.values[k] ?? DEFAULTS[k];

  const touch = (k: Key) => setTouched((t) => (t.has(k) ? t : new Set(t).add(k)));

  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: async (changes: [Key, string][]) => {
      if (changes.some(([k, v]) => !VALID[k].test(v))) throw new Error('setting');
      let saved: Settings | undefined;
      for (const [k, v] of changes) {
        saved = await putJson<Settings>(`/api/sheets/${encodeURIComponent(sheet)}/settings/${k}`, {
          value: v === '' ? null : v,
        });
      }
      return saved;
    },
    onSuccess: async (saved) => {
      setFields(EMPTY);
      setTouched(new Set());
      // the last save answers with every setting as stored, so it is shown as is (no re-read that would leave the
      // sheet half-loaded just as the new value shows)
      if (saved) qc.setQueryData(settingsKey(sheet), saved);
      else await qc.invalidateQueries({ queryKey: settingsKey(sheet) });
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
      now: <span data-testid={`setting-${k}-current`}>{current(k) ?? ''}</span>{' '}
    </>
  );

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const changes = SETTING_KEYS.filter((k) => touched.has(k)).map((k): [Key, string] => [k, fields[k].trim()]);
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(changes);
          });
        }}
      >
        {field('clerk-limit', 'Clerk limit', '0.00 (blank: no limit)')}
        {field('cap', 'Cap', '0.00 (blank: no cap)')}
        {field('floor', 'Floor', '0.00')}
        {field('terms', 'Terms (days)', '14')}
        {field('terms-A', 'Terms grade A (days)', 'blank: sheet terms')}
        {field('terms-B', 'Terms grade B (days)', 'blank: sheet terms')}
        {field('terms-C', 'Terms grade C (days)', 'blank: sheet terms')}
        {field('late-pct', 'Late percent', '0.00')}
        {field('policy-date', 'Policy date', 'YYYY-MM-DD (blank: today)')}
        {field('period-numbering-from', 'Period numbering from', 'YYYY-MM-DD (blank: off)')}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <span data-testid="settings-error" role="alert">
            {' '}Enter a clerk limit with up to two decimals (blank: no limit), a cap with up to two decimals (blank: no cap), a floor with up to two decimals, terms as a whole number of days, a grade's terms as a whole number of days (blank: the sheet's terms), a late percent with up to two decimals, a policy date as YYYY-MM-DD (blank: today), and a period-numbering-from date as YYYY-MM-DD (blank: off).
          </span>
        )}
      </form>
    </section>
  );
}

// The roles the sheet gives user names (any name not listed is a clerk), and a form that assigns one.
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
            placeholder="clerk or steward"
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
            {' '}Enter a user name and a role: clerk or steward.
          </span>
        )}
      </form>
    </section>
  );
}

export const contributions = [
  HomePage.fill({ order: 6, Component: SettingsPanel }),
  HomePage.fill({ order: 7, Component: RolesPanel }),
];
