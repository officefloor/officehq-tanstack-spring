import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey, peoplePath } from '../people/people';
import type { Person } from '../people/people';
import { dueKey } from '../due/due';
import { claimsRootKey } from '../claims/claims';
import { usePersonError } from '../people/personError';
import { useColumnShown } from '../columns/columns';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/**
 * A person's holds: held yes/no (whether they have any hold), one line per hold, and the control
 * that adds a hold from a date (blank: the sheet's today) to an optional to-date. A hold leaves the
 * person's OPEN and PENDING claims dated within it, that no statement binds, out of the live
 * totals, so the totals are re-read after a press.
 */
function HoldCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const showhold = useColumnShown(user, sheet, 'hold');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const hold = useMutation({
    onSettled: once.release,
    mutationFn: (body: { from: string | null; to: string | null }) =>
      postJson<Person>(`${peoplePath(sheet)}/${person.id}/hold`, { user, ...body }),
    onSuccess: async () => {
      setFrom('');
      setTo('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
      ]);
    },
    onError: () => setError('This person could not be held.'),
  });

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  const press = () => {
    setError('');
    const f = from.trim();
    const t = to.trim();
    if ((f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t))) {
      setError('Type dates as YYYY-MM-DD (a blank from-date is today, a blank to-date has no end).');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError('A hold cannot end before it starts.');
      return;
    }
    if (!once.take()) return;
    hold.mutate({ from: f === '' ? null : f, to: t === '' ? null : t });
  };

  return (
    <td>
      {showhold && <span data-testid="person-hold">{person.held ? 'yes' : 'no'}</span>}
      {person.holds.length > 0 && (
        <ul>
          {person.holds.map((h, i) => (
            <li key={i} data-testid="person-hold-line">
              {h.from} to {h.to ?? 'no end'}
            </li>
          ))}
        </ul>
      )}{' '}
      <input data-testid="person-hold-from" placeholder="From YYYY-MM-DD (blank: today)" value={from} onChange={field(setFrom)} />{' '}
      <input data-testid="person-hold-to" placeholder="To YYYY-MM-DD (blank: no end)" value={to} onChange={field(setTo)} />{' '}
      <button type="button" data-testid="person-hold-toggle" disabled={hold.isPending} onClick={press}>
        Hold
      </button>
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 35, Component: () => <th>On hold</th> }),
  PersonCells.fill({ order: 35, Component: HoldCell }),
];
