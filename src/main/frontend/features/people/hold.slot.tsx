import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useColumnShown } from './columns';
import { usePersonRowAction } from './usePersonRowAction';
import { peopleKey, type PersonView } from './usePeople';
import { poolsKey } from '../pools/usePools';

function HoldHead() {
  return <th>Hold</th>;
}

// Whether the person has any hold, a line per hold, and the dates and button that add one. A blank
// from-date takes the sheet's today, decided by the server; a blank to-date leaves the hold open-ended
// (a hold ends on its to-date, there is no release). Only the person's open (OPEN/PENDING) claims dated
// within a hold, and not bound by a statement, are left out of the live totals.
function PersonHold({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const showColumn = useColumnShown(user, 'hold');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();

  const hold = useSingleFlightMutation({
    mutationFn: (dates: { from: string; to: string }) =>
      postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/hold`, {
        from: dates.from || null,
        to: dates.to || null,
        user,
      }),
    onSuccess: async () => {
      setFrom('');
      setTo('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      // A hold in force on today moves the person's pool cuts to the other members.
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  const announce = usePersonRowAction(person.id, hold.reset);

  return (
    <td>
      {showColumn && <span data-testid="person-hold">{person.held ? 'yes' : 'no'}</span>}
      <ul>
        {(person.holds ?? []).map((h, i) => (
          <li key={i} data-testid="person-hold-line">
            {h.from} – {h.to ?? ''}
          </li>
        ))}
      </ul>
      <input
        type="date"
        data-testid="person-hold-from"
        aria-label="Hold from"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          hold.reset();
        }}
      />{' '}
      <input
        type="date"
        data-testid="person-hold-to"
        aria-label="Hold to"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          hold.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending}
        onClick={() => {
          announce();
          hold.reset();
          hold.mutate({ from: from.trim(), to: to.trim() });
        }}
      >
        Hold
      </button>
      {hold.isError && (
        <p role="alert" data-testid="person-error">
          The person could not be put on hold.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 45, Component: HoldHead }),
  PersonCells.fill({ order: 45, Component: PersonHold }),
];
