import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetMain } from '../../slots/defs/sheetMain';
import { AMOUNT } from '../claims/claims';
import { ROLES, settingsKey, useSettings } from './roles';
import type { RoleView, Settings } from './roles';

/** The sheet's settings: the clerk limit (blank for no limit). */
function SheetSettings({ sheetId, user }: { sheetId: string; user: string }) {
  const settings = useSettings(sheetId).data;
  const [limit, setLimit] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const save = useMutation({
    mutationFn: (value: string | null) =>
      postJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings/clerk-limit`, { user, value }),
    onSuccess: async (saved) => {
      queryClient.setQueryData(settingsKey(sheetId), saved);
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
    },
    onError: () => setError('That clerk limit could not be saved.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const value = limit.trim();
    if (value !== '' && !AMOUNT.test(value)) {
      setError('Enter a limit of 0.00 or more with up to two decimals, or leave it blank for no limit.');
      return;
    }
    once(() => save.mutateAsync(value === '' ? null : value));
  };

  return (
    <section data-testid="settings-panel">
      <h2>Settings</h2>
      <form onSubmit={submit}>
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            inputMode="decimal"
            value={limit}
            onChange={(e) => {
              setLimit(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-clerk-limit-current">{settings?.clerkLimit ?? ''}</span>
        </span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {error && (
          <p role="alert" data-testid="settings-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

/** The roles given on the sheet, and the form that gives a user name a role. */
function Roles({ sheetId, user }: { sheetId: string; user: string }) {
  const roles = useSettings(sheetId).data?.roles ?? [];
  const [fields, setFields] = useState({ userName: '', role: '' });
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const save = useMutation({
    mutationFn: (f: { userName: string; role: string }) =>
      postJson<RoleView>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`, { user, ...f }),
    onSuccess: async () => {
      setFields({ userName: '', role: '' });
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
    },
    onError: () => setError('That role could not be set.'),
  });

  const change = (f: Partial<typeof fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const userName = fields.userName.trim();
    const role = fields.role.trim().toLowerCase();
    if (!/^\S+$/.test(userName)) {
      setError('Enter a user name with no spaces.');
      return;
    }
    if (!(ROLES as readonly string[]).includes(role)) {
      setError(`Enter a role: ${ROLES.join(' or ')}.`);
      return;
    }
    once(() => save.mutateAsync({ userName, role }));
  };

  return (
    <section data-testid="roles-panel">
      <h2>Roles</h2>
      <form onSubmit={submit}>
        <label>
          User{' '}
          <input data-testid="role-form-user" value={fields.userName} onChange={(e) => change({ userName: e.target.value })} />
        </label>{' '}
        <label>
          Role{' '}
          <input
            data-testid="role-form-role"
            list="role-options"
            value={fields.role}
            onChange={(e) => change({ role: e.target.value })}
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
      <p>Anyone not listed is a clerk.</p>
      <table data-testid="role-list">
        <thead>
          <tr>
            <th>User</th>
            <th>Role</th>
          </tr>
        </thead>
        <tbody>
          {roles.map((r) => (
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

export const contributions = [
  SheetMain.fill({ order: 3, Component: SheetSettings }),
  SheetMain.fill({ order: 4, Component: Roles }),
];
