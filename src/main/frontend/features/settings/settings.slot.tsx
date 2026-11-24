import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { rolesKey, setClerkLimit, setFloor, setRole, settingsKey, useRoles, useSettings } from './settings';

// The sheet's settings (the clerk limit: the highest due a clerk may settle; blank for no limit;
// and the floor: every live due is at least it) and the roles it gives user names (clerk, the default, or steward).
function Settings({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const settings = useSettings(sheetId);
  const [limit, setLimit] = useState('');
  const [floor, setFloorValue] = useState('');
  const submitOnce = useSubmitOnce();

  // One save for the form: a floor typed in is saved (with the clerk limit when one is typed too);
  // with no floor typed, the clerk limit is saved (blank: no limit).
  const save = useMutation({
    mutationFn: async (f: { limit: string; floor: string }) => {
      if (f.floor.trim() === '') return setClerkLimit(sheetId, f.limit, user);
      // Refuse a malformed floor before saving anything, so a refused save writes nothing.
      if (!/^\d+(\.\d{1,2})?$/.test(f.floor.trim())) throw new Error('a floor is 0.00 or more with up to two decimals');
      if (f.limit.trim() !== '') await setClerkLimit(sheetId, f.limit, user);
      return setFloor(sheetId, f.floor, user);
    },
    onSuccess: async () => {
      setLimit('');
      setFloorValue('');
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
    },
  });

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        data-testid="settings-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync({ limit, floor });
          });
        }}
      >
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            inputMode="decimal"
            value={limit}
            onChange={(e) => {
              setLimit(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</span>
        </span>{' '}
        <label>
          Floor{' '}
          <input
            data-testid="setting-floor"
            inputMode="decimal"
            value={floor}
            onChange={(e) => {
              setFloorValue(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-floor-current">{settings.data?.floor ?? ''}</span>
        </span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <span data-testid="settings-error" role="alert">
            A clerk limit is blank (no limit) or an amount of 0.00 or more with up to two decimals; a
            floor is an amount of 0.00 or more with up to two decimals.
          </span>
        )}
      </form>
      <Roles sheetId={sheetId} />
    </section>
  );
}

function Roles({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const roles = useRoles(sheetId);
  const [form, setForm] = useState({ name: '', role: '' });
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (f: { name: string; role: string }) => {
      if (f.name.trim() === '') return Promise.reject(new Error('a user name is required'));
      return setRole(sheetId, f.name, f.role, user);
    },
    onSuccess: async () => {
      setForm({ name: '', role: '' });
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheetId) });
    },
  });

  const change = (patch: Partial<typeof form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  return (
    <>
      <h3>Roles</h3>
      <form
        data-testid="role-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <label>
          User{' '}
          <input data-testid="role-form-user" value={form.name} onChange={(e) => change({ name: e.target.value })} />
        </label>{' '}
        <label>
          Role{' '}
          <input
            data-testid="role-form-role"
            list="role-options"
            value={form.role}
            onChange={(e) => change({ role: e.target.value })}
          />
          <datalist id="role-options">
            <option value="clerk" />
            <option value="steward" />
          </datalist>
        </label>{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {save.isError && (
          <span data-testid="role-form-error" role="alert">
            A role needs a user name and a role of clerk or steward.
          </span>
        )}
      </form>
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
    </>
  );
}

export const contribution = HomeMain.fill({ order: 7, Component: Settings });
