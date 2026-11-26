import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { ROLES, rolesKey, useRoles } from './useRoles';
import type { RoleEntry } from './useRoles';

/**
 * The sheet's roles: each user name given a role, and the form that gives one. Any name not listed
 * is a clerk. A role that is not clerk, steward, viewer or restricted is refused (400); a viewer may set none (403).
 */
function Roles({ sheetId, user }: { sheetId: string; user: string }) {
  const roles = useRoles(sheetId);
  const [name, setName] = useState('');
  const [role, setRole] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; role: string; user: string }) =>
      putJson<RoleEntry>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheetId) });
      setName('');
      setRole('');
    },
  });

  return (
    <section data-testid="roles">
      <h2>Roles</h2>
      <form
        data-testid="role-form"
        onSubmit={(e) => {
          e.preventDefault();
          submit({ name: name.trim(), role: role.trim(), user });
        }}
      >
        <input
          data-testid="role-form-user"
          placeholder="User name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            save.reset();
          }}
        />{' '}
        <input
          data-testid="role-form-role"
          placeholder={ROLES.join(' or ')}
          list="role-options"
          value={role}
          onChange={(e) => {
            setRole(e.target.value);
            save.reset();
          }}
        />
        <datalist id="role-options">
          {ROLES.map((r) => <option key={r} value={r} />)}
        </datalist>{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {save.isError && (
          <p role="alert" data-testid="role-form-error">
            A role needs a user name and is one of {ROLES.join(', ')}; a viewer may not set roles.
          </p>
        )}
      </form>
      {roles.isError && <p role="alert" data-testid="roles-error">The roles could not be read.</p>}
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

export const contribution = SheetBody.fill({ order: 6, Component: Roles });
