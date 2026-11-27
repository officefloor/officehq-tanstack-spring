import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// Delegation of the steward role: a steward gives a user the steward role from a from-date to a
// to-date, both inclusive, by the sheet's today. While the sheet's today is within the range, the
// user acts as a steward in every rule, and their changes are audited for the steward who delegated.

type DelegationRow = { id: number; user: string; from: string; to: string; steward: string };

const delegationsKey = (sheet: string) => ['sheet', sheet, 'delegations'] as const;

function Delegations() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <DelegationsPanel key={sheet} />;
}

type Form = { user: string; from: string; to: string };
const EMPTY: Form = { user: '', from: '', to: '' };

function DelegationsPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  const delegations = useQuery({
    queryKey: delegationsKey(sheet),
    queryFn: () => getJson<DelegationRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/delegations`),
    enabled: sheet !== '',
  });

  const save = useMutation({
    mutationFn: (v: Form) =>
      postJson<DelegationRow>(`/api/sheets/${encodeURIComponent(sheet)}/delegations`, {
        user: v.user.trim(),
        from: v.from.trim(),
        to: v.to.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setForm(EMPTY);
      // a delegation changes who acts as a steward: every rule may now decide differently
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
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
    <section data-testid="delegations">
      <h2>Delegations</h2>
      <form onSubmit={submit} data-testid="delegate-form">
        <input
          data-testid="delegate-user"
          placeholder="User name"
          value={form.user}
          onChange={(e) => change({ user: e.target.value })}
        />
        <input
          data-testid="delegate-from"
          placeholder="From (yyyy-mm-dd, blank: today)"
          value={form.from}
          onChange={(e) => change({ from: e.target.value })}
        />
        <input
          data-testid="delegate-to"
          placeholder="To (yyyy-mm-dd)"
          value={form.to}
          onChange={(e) => change({ to: e.target.value })}
        />
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate steward role
        </button>
        {save.isError && (
          <span data-testid="delegate-error">
            Only a steward may delegate: enter a user name, a from-date (yyyy-mm-dd, or blank for the sheet's
            today) and a to-date on or after it.
          </span>
        )}
      </form>
      <table data-testid="delegate-rows">
        <thead>
          <tr>
            <th>User</th>
            <th>From</th>
            <th>To</th>
            <th>For steward</th>
          </tr>
        </thead>
        <tbody>
          {(delegations.data ?? []).map((d) => (
            <tr key={d.id} data-testid="delegate-line">
              <td data-testid="delegate-line-user">{d.user}</td>
              <td data-testid="delegate-line-from">{d.from}</td>
              <td data-testid="delegate-line-to">{d.to}</td>
              <td data-testid="delegate-line-steward">{d.steward}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.5, Component: Delegations });
