import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetMain } from '../../slots/defs/sheetMain';
import { delegationsKey, useDelegations } from './delegation';
import type { DelegationView } from './delegation';

/** A date as entered: yyyy-mm-dd, a real day. */
function isDate(v: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(v)) return false;
  const d = new Date(`${v}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === v;
}

type Fields = { userName: string; from: string; to: string };
const EMPTY: Fields = { userName: '', from: '', to: '' };

/** The delegations of the steward role, and the form by which a steward delegates it to a user
 *  from a date (blank: the sheet's today) to a date (blank: the from-date), inclusive. */
function Delegation({ sheetId, user }: { sheetId: string; user: string }) {
  const delegations = useDelegations(sheetId).data ?? [];
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const save = useMutation({
    mutationFn: (f: { userName: string; from: string | null; to: string | null }) =>
      postJson<DelegationView>(`/api/sheets/${encodeURIComponent(sheetId)}/delegations`, { user, ...f }),
    onSuccess: async () => {
      setFields(EMPTY);
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
    onError: () => setError('That delegation could not be made: only a steward may delegate, to a date not before the from-date.'),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const userName = fields.userName.trim();
    const from = fields.from.trim();
    const to = fields.to.trim();
    if (!/^\S+$/.test(userName)) {
      setError('Enter a user name with no spaces.');
      return;
    }
    if ((from !== '' && !isDate(from)) || (to !== '' && !isDate(to))) {
      setError('Enter dates as yyyy-mm-dd.');
      return;
    }
    if (from !== '' && to !== '' && to < from) {
      setError('The to-date is before the from-date.');
      return;
    }
    once(() => save.mutateAsync({ userName, from: from || null, to: to || null }));
  };

  return (
    <section data-testid="delegate-panel">
      <h2>Delegate the steward role</h2>
      <form onSubmit={submit}>
        <label>
          User{' '}
          <input data-testid="delegate-user" value={fields.userName} onChange={(e) => change({ userName: e.target.value })} />
        </label>{' '}
        <label>
          From (blank: today){' '}
          <input data-testid="delegate-from" placeholder="yyyy-mm-dd" value={fields.from} onChange={(e) => change({ from: e.target.value })} />
        </label>{' '}
        <label>
          To (inclusive){' '}
          <input data-testid="delegate-to" placeholder="yyyy-mm-dd" value={fields.to} onChange={(e) => change({ to: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate
        </button>
        {error && (
          <p role="alert" data-testid="delegate-error">
            {error}
          </p>
        )}
      </form>
      <ul data-testid="delegate-list">
        {delegations.map((d) => (
          <li key={d.id} data-testid="delegate-line">
            {d.user} acts as a steward for {d.steward} from {d.from} to {d.to}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 5, Component: Delegation });
