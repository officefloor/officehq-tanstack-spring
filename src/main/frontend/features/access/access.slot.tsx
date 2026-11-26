import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { rolesKey, settingsKey, useRoles, useSettings, type RoleView, type SettingsView } from './useAccess';

const ROLES = ['clerk', 'steward'];
const LIMIT = /^\d{1,12}(\.\d{1,2})?$/;

// The sheet's settings: its clerk limit (two decimals; blank for no limit). A clerk settles a claim
// only when its due is at or below the limit.
function Settings({ sheetId, user }: { sheetId: string; user: string }) {
  const settings = useSettings(sheetId);
  const [limit, setLimit] = useState('');
  const queryClient = useQueryClient();
  const save = useSingleFlightMutation({
    mutationFn: (value: string) => {
      if (value !== '' && !LIMIT.test(value)) return Promise.reject(new Error('invalid limit'));
      return postJson<SettingsView>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`, { clerkLimit: value, user });
    },
    onSuccess: async (res) => {
      setLimit('');
      queryClient.setQueryData(settingsKey(sheetId), res);
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
    },
  });

  return (
    <section data-testid="settings-panel">
      <h2>Settings</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate(limit.trim());
        }}
      >
        <p>
          Clerk limit: <strong data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</strong>
        </p>
        <label>
          New clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            inputMode="decimal"
            placeholder="blank: no limit"
            value={limit}
            onChange={(e) => {
              setLimit(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <p role="alert" data-testid="settings-error">
            The clerk limit is a number of 0.00 or more with at most two decimals, or blank for no limit.
          </p>
        )}
      </form>
    </section>
  );
}

// The sheet's roles: each user name given one, and a form that gives a name a role (clerk or
// steward). Any name not listed is a clerk. An unknown role is refused with the form's error.
function Roles({ sheetId, user }: { sheetId: string; user: string }) {
  const roles = useRoles(sheetId);
  const [fields, setFields] = useState({ name: '', role: '' });
  const queryClient = useQueryClient();
  const save = useSingleFlightMutation({
    mutationFn: (f: { name: string; role: string }) => {
      if (f.name === '' || !ROLES.includes(f.role)) return Promise.reject(new Error('invalid role'));
      return postJson<RoleView>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`, { ...f, user });
    },
    onSuccess: async () => {
      setFields({ name: '', role: '' });
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheetId) });
    },
  });
  const change = (key: 'name' | 'role') => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields({ ...fields, [key]: e.target.value });
    save.reset();
  };

  return (
    <section data-testid="roles-panel">
      <h2>Roles</h2>
      <table data-testid="role-list">
        <thead>
          <tr>
            <th>User</th>
            <th>Role</th>
          </tr>
        </thead>
        <tbody>
          {(roles.data ?? []).map((r) => (
            <tr key={r.name} data-testid={`role-row-${r.name}`}>
              <td data-testid="role-user">{r.name}</td>
              <td data-testid="role-value">{r.role}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        data-testid="role-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({ name: fields.name.trim(), role: fields.role.trim() });
        }}
      >
        <label>
          User <input data-testid="role-form-user" value={fields.name} onChange={change('name')} />
        </label>{' '}
        <label>
          Role{' '}
          <input data-testid="role-form-role" list="role-options" value={fields.role} onChange={change('role')} />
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
          <p role="alert" data-testid="role-form-error">
            A role needs a user name and is either clerk or steward.
          </p>
        )}
      </form>
    </section>
  );
}

export const contributions = [
  SheetBody.fill({ order: 3, Component: Settings }),
  SheetBody.fill({ order: 4, Component: Roles }),
];
