import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { LIMIT, ROLES, rolesKey, settingsKey, sheetPath, useRoles, useSettings } from './access';
import type { RoleAssignment, Settings } from './access';

/** The sheet's settings: the clerk limit (the highest due a clerk may settle; blank: no limit). */
function SheetSettings({ user, sheet }: { user: string; sheet: string }) {
  const settings = useSettings(sheet);
  const queryClient = useQueryClient();
  const [limit, setLimit] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (value: string) =>
      putJson<Settings>(`${sheetPath(sheet)}/settings/clerk-limit`, { user, value }),
    onSuccess: async (saved) => {
      queryClient.setQueryData(settingsKey(sheet), saved);
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheet) });
      setLimit('');
    },
    onError: () => setError('That setting could not be saved.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const v = limit.trim();
    if (!LIMIT.test(v)) {
      setError('Type a clerk limit of 0.00 or more, with up to two decimals, or leave it blank for no limit.');
      return;
    }
    if (!once.take()) return;
    save.mutate(v);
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
      setError('Type a role: clerk or steward.');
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
            placeholder="clerk or steward"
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

export const contributions = [
  SheetPanels.fill({ order: 8, Component: SheetSettings }),
  SheetPanels.fill({ order: 9, Component: Roles }),
];
