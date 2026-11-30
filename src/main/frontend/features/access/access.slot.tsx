import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { LIMIT, ROLES, useRoles, useSaveSettings, useSetRole, useSettings } from './access';

/** The form to assign a role to a user name, and every role assigned (any other name is a clerk). */
function Roles({ sheet }: { sheet: string }) {
  const roles = useRoles(sheet);
  const save = useSetRole(sheet);
  const [name, setName] = useState('');
  const [role, setRole] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    save.reset();
  };
  return (
    <section data-testid="roles">
      <h2>Roles</h2>
      <form
        data-testid="role-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const n = name.trim();
          const r = role.trim();
          if (n === '' || !(ROLES as readonly string[]).includes(r)) {
            setInvalid(true);
            return;
          }
          save.mutate({ name: n, role: r });
        }}
      >
        <label>
          User{' '}
          <input data-testid="role-form-user" value={name} onChange={(e) => { setName(e.target.value); changed(); }} />
        </label>{' '}
        <label>
          Role{' '}
          <input
            data-testid="role-form-role"
            list="role-names"
            placeholder={ROLES.join(' or ')}
            value={role}
            onChange={(e) => { setRole(e.target.value); changed(); }}
          />
          <datalist id="role-names">
            {ROLES.map((r) => <option key={r} value={r} />)}
          </datalist>
        </label>{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {(invalid || save.isError) && (
          <p data-testid="role-form-error">
            {invalid ? `Give a user name and a role: ${ROLES.join(' or ')}.` : 'Could not set the role.'}
          </p>
        )}
      </form>
      {roles.isError && <p data-testid="roles-error">Could not load the roles.</p>}
      <table data-testid="roles-list">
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

/** The sheet's settings: the clerk limit in force, and the form to change it. */
function Settings({ sheet }: { sheet: string }) {
  const settings = useSettings(sheet);
  const save = useSaveSettings(sheet);
  const [limit, setLimit] = useState('');
  const [invalid, setInvalid] = useState(false);
  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        data-testid="settings-form"
        onSubmit={(e) => {
          e.preventDefault();
          setInvalid(false);
          save.reset();
          const value = limit.trim();
          if (!LIMIT.test(value)) {
            setInvalid(true);
            return;
          }
          save.mutate({ clerkLimit: value });
        }}
      >
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            placeholder="0.00 (blank: no limit)"
            size={10}
            value={limit}
            onChange={(e) => {
              setLimit(e.target.value);
              setInvalid(false);
              save.reset();
            }}
          />
        </label>{' '}
        In force <span data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {(invalid || save.isError || settings.isError) && (
          <p data-testid="settings-error">
            {invalid
              ? 'A clerk limit is a number of 0.00 or more, with up to two decimals, or blank for no limit.'
              : settings.isError
              ? 'Could not load the settings.'
              : 'Could not save the settings.'}
          </p>
        )}
      </form>
    </section>
  );
}

export const contributions = [
  SheetBody.fill({ order: 3, Component: Roles }),
  SheetBody.fill({ order: 4, Component: Settings }),
];
