import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';
import { useShowsColumn } from '../columns/columns';

function HoldHead() {
  return <th>Hold</th>;
}

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** Whether the person has any hold, each of their holds, and the control that adds a hold from a
 *  date (the sheet's today when left blank) to an optional to-date. Their open (OPEN or PENDING)
 *  claims dated within a hold, and not bound by a statement, count in no live total. */
function PersonHold({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shows = useShowsColumn(sheetId, user);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const hold = useMutation({
    mutationFn: (h: { from: string; to: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/hold`, {
        user,
        from: h.from === '' ? null : h.from,
        to: h.to === '' ? null : h.to,
      }),
    onSuccess: async () => {
      setFrom('');
      setTo('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: () => setError('That person could not be held.'),
  });
  const holds = person.holds ?? [];
  return (
    <td>
      {shows('hold') && (
        <>
        held <span data-testid="person-hold">{holds.length > 0 ? 'yes' : 'no'}</span>{' '}
        </>
      )}
      <ul>
        {holds.map((h, i) => (
          <li key={i} data-testid="person-hold-line">
            {h.from ?? 'start'} – {h.to ?? 'open'}
          </li>
        ))}
      </ul>
      from{' '}
      <input
        type="date"
        data-testid="person-hold-from"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          setError('');
        }}
      />{' '}
      to{' '}
      <input
        type="date"
        data-testid="person-hold-to"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending}
        onClick={() => {
          act();
          const f = from.trim();
          const t = to.trim();
          if ((f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t))) {
            setError('Enter a date (yyyy-mm-dd).');
            return;
          }
          if (f !== '' && t !== '' && t < f) {
            setError('A hold cannot end before it starts.');
            return;
          }
          once(() => hold.mutateAsync({ from: f, to: t }));
        }}
      >
        Hold
      </button>
      {error && (
        <span role="alert" data-testid="person-error">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 55, Component: HoldHead }),
  PersonRow.fill({ order: 55, Component: PersonHold }),
];
