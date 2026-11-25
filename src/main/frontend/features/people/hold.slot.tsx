import { useState } from 'react';
import { useColumnShown } from '../columns/useColumns';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey } from './usePeople';
import { poolsKey } from '../pools/usePools';
import { useRowAction } from './useRowAction';
import type { Person } from './usePeople';

/**
 * Whether a person has any hold, their holds (one line each), and the dates and button that add a
 * hold: from the from-date (blank: the sheet's today) to the to-date (blank: open-ended). Their OPEN
 * claims dated within a hold, unless bound by a statement, count in no live total. A hold ends on
 * its to-date; there is no release. A refused hold shows the person's error, which goes as soon as
 * a date is changed or the next action on the row is taken.
 */
function PersonHold({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shown = useColumnShown(sheetId, user);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();
  const [hold, submit] = useSubmitOnce({
    mutationFn: (body: { from: string | null; to: string | null; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/hold`, body),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) }),
      ]);
      setFrom('');
      setTo('');
    },
  });
  const taken = useRowAction(person.id, hold.reset);
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    hold.reset();
  };

  return (
    <>
      {shown('hold') && <td data-testid="person-hold">{person.held ? 'yes' : 'no'}</td>}
      <td>
        <ul>
          {person.holds.map((h, i) => (
            <li key={i} data-testid="person-hold-line">
              {h.from} to {h.to ?? 'open'}
            </li>
          ))}
        </ul>
        <input type="date" data-testid="person-hold-from" aria-label="Hold from" value={from} onChange={field(setFrom)} />{' '}
        <input type="date" data-testid="person-hold-to" aria-label="Hold to" value={to} onChange={field(setTo)} />{' '}
        <button
          type="button"
          data-testid="person-hold-toggle"
          disabled={hold.isPending}
          onClick={() => {
            taken();
            submit({ from: from.trim() || null, to: to.trim() || null, user });
          }}
        >
          Hold
        </button>
        {hold.isError && <span role="alert" data-testid="person-error"> The hold could not be added.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 40,
    Component: ({ sheetId, user }: { sheetId: string; user: string }) => {
      const shown = useColumnShown(sheetId, user);
      return (
      <>
        {shown('hold') && <th>On hold</th>}
        <th>Holds</th>
      </>
      );
    },
  }),
  PersonCells.fill({ order: 40, Component: PersonHold }),
];
