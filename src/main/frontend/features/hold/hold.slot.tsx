import { Col } from '../columns/columns';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { holdPerson, peopleKey } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The "Hold" column of the people table: whether the person has any hold, a line per hold, and a
// from-date (blank for the sheet's today) and to-date (blank: open-ended) with the button that puts
// a hold on them. Their claims still count in every total; a hold in force on the sheet's today only
// takes away their cut of a pool. A hold ends on its to-date; there is no release.
function HoldCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useRowError(person.id);

  const hold = useSingleMutation({
    mutationFn: (f: { from: string; to: string }) => holdPerson(sheetId, person.id, f.from, f.to, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setFrom('');
      setTo('');
    },
    onError: () => setError('The person could not be held.'),
  });

  return (
    <td>
      <Col id="hold"><span data-testid="person-hold">{person.held ? 'yes' : 'no'}</span></Col>
      <ul>
        {(person.holds ?? []).map((h, i) => (
          <li key={i} data-testid="person-hold-line">
            {h.from ?? '…'} – {h.to ?? 'open'}
          </li>
        ))}
      </ul>
      <input
        data-testid="person-hold-from"
        aria-label="Hold from"
        placeholder="from yyyy-mm-dd"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          setError('');
        }}
      />{' '}
      <input
        data-testid="person-hold-to"
        aria-label="Hold to"
        placeholder="to (open)"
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
          setError('');
          const f = { from: from.trim(), to: to.trim() };
          if ((f.from !== '' && !DATE.test(f.from)) || (f.to !== '' && !DATE.test(f.to))) {
            setError('A hold date is yyyy-mm-dd.');
            return;
          }
          if (f.from !== '' && f.to !== '' && f.to < f.from) {
            setError('A hold cannot end before it starts.');
            return;
          }
          hold.mutate(f);
        }}
      >
        Hold
      </button>
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 45, Component: () => <th>Hold</th> }),
  PersonColumnCells.fill({ order: 45, Component: HoldCell }),
];
