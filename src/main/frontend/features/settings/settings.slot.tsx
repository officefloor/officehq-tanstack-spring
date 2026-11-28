import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { LIMIT, ROLES, rolesKey, settingsKey, useRoles, useSettings, type RoleRow, type Settings } from './settings';

// The sheet's settings: the clerk limit (the largest due a clerk may settle; blank: no limit).
function SettingsPanel({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const settings = useSettings(sheet);
  const [limit, setLimit] = useState('');
  const current = settings.data?.values['clerk-limit'] ?? null;

  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (value: string) => {
      if (!LIMIT.test(value)) return Promise.reject(new Error('limit'));
      return putJson<Settings>(`/api/sheets/${encodeURIComponent(sheet)}/settings/clerk-limit`, {
        value: value === '' ? null : value,
      });
    },
    onSuccess: async (saved) => {
      setLimit('');
      qc.setQueryData(settingsKey(sheet), saved);
      await qc.invalidateQueries({ queryKey: settingsKey(sheet) });
    },
  });

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(limit.trim());
          });
        }}
      >
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            placeholder="0.00 (blank: no limit)"
            value={limit}
            onChange={(e) => {
              setLimit(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        now: <span data-testid="setting-clerk-limit-current">{current ?? ''}</span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <span data-testid="settings-error" role="alert">
            {' '}Enter a clerk limit with up to two decimals, or leave it blank for no limit.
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
