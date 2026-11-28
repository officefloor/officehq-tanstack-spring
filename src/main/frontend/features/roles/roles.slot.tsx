import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, putJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// The sheet's roles: a user name given a role, clerk (the default for any name), steward or
// viewer (sees everything, changes nothing) or restricted (a clerk who sees on the people list only
// the people of the crews they lead or belong to, and themselves). A
// steward settles any claim; a clerk only one whose due is within the sheet's clerk limit.

type RoleRow = { user: string; role: string };

const rolesKey = (sheet: string) => ['sheet', sheet, 'roles'] as const;

function Roles() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <RolesPanel key={sheet} />;
}

type Form = { user: string; role: string };
const EMPTY: Form = { user: '', role: '' };

function RolesPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  const roles = useQuery({
    queryKey: rolesKey(sheet),
    queryFn: () => getJson<RoleRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/roles`),
    enabled: sheet !== '',
  });

  const save = useMutation({
    mutationFn: (v: Form) =>
      putJson<RoleRow>(`/api/sheets/${encodeURIComponent(sheet)}/roles`, {
        user: v.user.trim(),
        role: v.role.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheet) });
    },
  });
  const submitSave = useSubmitOnce(save);

  if (!user || !sheet) return null;

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave(form);
  };

  return (
    <section data-testid="roles">
      <h2>Roles</h2>
      <form onSubmit={submit} data-testid="role-form">
        <input
          data-testid="role-form-user"
          placeholder="User name"
          value={form.user}
          onChange={(e) => change({ user: e.target.value })}
        />
        <input
          data-testid="role-form-role"
          placeholder="Role (clerk, steward, viewer or restricted)"
          list="role-options"
          value={form.role}
          onChange={(e) => change({ role: e.target.value })}
        />
        <datalist id="role-options">
          <option value="clerk" />
          <option value="steward" />
          <option value="viewer" />
          <option value="restricted" />
        </datalist>
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {save.isError && (
          <span data-testid="role-form-error">Enter a user name and a role: clerk, steward, viewer or restricted.</span>
        )}
      </form>
      <table data-testid="role-rows">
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

export const contribution = HomeMain.fill({ order: 7, Component: Roles });
