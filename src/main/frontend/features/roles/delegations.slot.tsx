import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

/** A steward's delegation of the steward role to a user, from a from-date to a to-date, inclusive. */
export type DelegationEntry = { id: number; user: string; delegator: string; from: string; to: string };

export const delegationsKey = (sheetId: string) => ['sheet', sheetId, 'delegations'] as const;

/**
 * The sheet's delegations (one line each) and the form that adds one: a steward gives a user the
 * steward role from the from-date to the to-date (either blank: the sheet's today). While the
 * sheet's today is inside the range the user acts as a steward in every rule. Anyone but a steward
 * (403), or a to-date before the from-date (400), is refused with the form's error, which goes as
 * soon as the form is changed or submitted again.
 */
function Delegations({ sheetId, user }: { sheetId: string; user: string }) {
  const list = useQuery({
    queryKey: delegationsKey(sheetId),
    queryFn: () => getJson<DelegationEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/delegations`),
  });
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; from: string | null; to: string | null; user: string }) =>
      postJson<DelegationEntry>(`/api/sheets/${encodeURIComponent(sheetId)}/delegations`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: delegationsKey(sheetId) });
      setName('');
      setFrom('');
      setTo('');
    },
  });
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    save.reset();
  };

  return (
    <section data-testid="delegations">
      <h2>Delegations</h2>
      <form
        data-testid="delegate-form"
        onSubmit={(e) => {
          e.preventDefault();
          submit({ name: name.trim(), from: from.trim() || null, to: to.trim() || null, user });
        }}
      >
        <input data-testid="delegate-user" placeholder="User name" value={name} onChange={field(setName)} />{' '}
        <input type="date" data-testid="delegate-from" aria-label="Delegate from" value={from} onChange={field(setFrom)} />{' '}
        <input type="date" data-testid="delegate-to" aria-label="Delegate to" value={to} onChange={field(setTo)} />{' '}
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate
        </button>
        {save.isError && (
          <p role="alert" data-testid="delegate-error">
            Only a steward may delegate, to a user name, with a to-date on or after the from-date.
          </p>
        )}
      </form>
      {list.isError && <p role="alert" data-testid="delegations-error">The delegations could not be read.</p>}
      <ul>
        {(list.data ?? []).map((d) => (
          <li key={d.id} data-testid="delegate-line">
            {d.user} for {d.delegator}: {d.from} to {d.to}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 6, Component: Delegations });
