import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { LIMIT, ROLES, rolesKey, saveSettings, setRole, settingsKey, useRoles, useSettings } from './settingsQuery';

// The sheet's settings: the clerk limit (the largest due a clerk may settle), and the role each
// user name holds — clerk (the default for any name) or steward (settles anything).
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
      <LimitForm sheetId={sheetId} user={user} />
      <p>
        Clerk limit in force:{' '}
        <span data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</span>
        {settings.data && settings.data.clerkLimit === null && ' (none)'}
      </p>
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

function LimitForm({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [limit, setLimit] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (v: string) => saveSettings(sheetId, v, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
      setLimit('');
    },
    onError: () => setError('The settings could not be saved.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const l = limit.trim();
    if (l !== '' && !LIMIT.test(l)) {
      setError('A clerk limit is an amount, 0.00 or more, with up to two decimals, or blank for no limit.');
      return;
    }
    save.mutate(l);
  };

  return (
    <form onSubmit={submit} data-testid="settings-form">
      <label>
        Clerk limit{' '}
        <input
          data-testid="setting-clerk-limit"
          inputMode="decimal"
          placeholder="no limit"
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
      setError(`A role is ${ROLES.join(' or ')}.`);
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
