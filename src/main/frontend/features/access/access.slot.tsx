import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { FLOOR, LIMIT, ROLES, TERMS, type SettingsFields, useRoles, useSaveSettings, useSetRole, useSettings } from './access';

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

/** The sheet's settings: the clerk limit, the floor and the terms in force, and the form to change them. Each
 *  field shows the value in force until typed into; only the settings typed into (null: not) since
 *  the last save are saved, so saving one leaves the other as it is. */
function Settings({ sheet }: { sheet: string }) {
  const settings = useSettings(sheet);
  const save = useSaveSettings(sheet);
  const [limit, setLimit] = useState<string | null>(null);
  const [floor, setFloor] = useState<string | null>(null);
  const [terms, setTerms] = useState<string | null>(null);
  const [invalid, setInvalid] = useState<string | null>(null);
  const typed = (set: (v: string) => void) => (e: { currentTarget: HTMLInputElement }) => {
    set(e.currentTarget.value);
    setInvalid(null);
    save.reset();
  };
  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        data-testid="settings-form"
        onSubmit={(e) => {
          e.preventDefault();
          setInvalid(null);
          save.reset();
          const fields: SettingsFields = {};
          if (limit !== null) {
            const value = limit.trim();
            if (!LIMIT.test(value)) {
              setInvalid('A clerk limit is a number of 0.00 or more, with up to two decimals, or blank for no limit.');
              return;
            }
            fields.clerkLimit = value;
          }
          if (floor !== null) {
            const value = floor.trim();
            if (!FLOOR.test(value)) {
              setInvalid('A floor is a number of 0.00 or more, with up to two decimals.');
              return;
            }
            fields.floor = value;
          }
          if (terms !== null) {
            const value = terms.trim();
            if (!TERMS.test(value)) {
              setInvalid('Terms are a whole number of days, 0 or more.');
              return;
            }
            fields.terms = value;
          }
          save.mutate(fields, {
            onSuccess: () => {
              setLimit(null);
              setFloor(null);
              setTerms(null);
            },
          });
        }}
      >
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            placeholder="0.00 (blank: no limit)"
            size={10}
            value={limit ?? settings.data?.clerkLimit ?? ''}
            // onInput as well: typing the value already shown still counts as setting it
            onInput={typed(setLimit)}
            onChange={typed(setLimit)}
          />
        </label>{' '}
        In force <span data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</span>{' '}
        <label>
          Floor{' '}
          <input
            data-testid="setting-floor"
            placeholder="0.00"
            size={10}
            value={floor ?? settings.data?.floor ?? ''}
            onInput={typed(setFloor)}
            onChange={typed(setFloor)}
          />
        </label>{' '}
        In force <span data-testid="setting-floor-current">{settings.data?.floor ?? ''}</span>{' '}
        <label>
          Terms (days){' '}
          <input
            data-testid="setting-terms"
            placeholder="14"
            size={5}
            value={terms ?? settings.data?.terms ?? ''}
            onInput={typed(setTerms)}
            onChange={typed(setTerms)}
          />
        </label>{' '}
        In force <span data-testid="setting-terms-current">{settings.data?.terms ?? ''}</span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {(invalid !== null || save.isError || settings.isError) && (
          <p data-testid="settings-error">
            {invalid !== null
              ? invalid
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
