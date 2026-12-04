import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useRoles, useSetRole } from './useAccess';

/** The roles set on the sheet, and the form that gives a user name a role (clerk, steward, viewer or restricted). */
function Roles({ sheetId }: { sheetId: string }) {
  const roles = useRoles(sheetId).data ?? [];
  const save = useSetRole(sheetId);
  const submitOnce = useSubmitOnce(save);
  const [user, setUser] = useState('');
  const [role, setRole] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce({ user, role });
  };

  const field = (testid: string, label: string, value: string, set: (v: string) => void, placeholder?: string) => (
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
    </label>
  );

  return (
    <section data-testid="roles">
      <h2>Roles</h2>
      <p>Anyone not listed is a clerk.</p>
      <form data-testid="role-form" onSubmit={submit}>
        {field('role-form-user', 'User', user, setUser)}{' '}
        {field('role-form-role', 'Role', role, setRole, 'clerk, steward, viewer or restricted')}{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {save.isError && (
          <p role="alert" data-testid="role-form-error">
            Enter a user name and a role: clerk, steward, viewer or restricted.
          </p>
        )}
      </form>
      <table data-testid="role-list">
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

export const contribution = SheetView.fill({ order: 7, Component: Roles });
