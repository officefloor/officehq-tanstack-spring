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
 * Whether a person is retired and from when, and the date and button that retire them (a blank
 * date takes the sheet's today). A retired person drops out of the list unless "show retired" is
 * on; their claims keep counting. A refused retire shows the person's error, which goes as soon as
 * the date is changed or the next action on the row is taken. A retired person can be unretired
 * (on the sheet's today); their past retirements are listed, one line each, from to the day
 * unretired. Unretiring anyone not retired is refused with the person's error.
 */
function PersonRetire({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shown = useColumnShown(sheetId, user);
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();
  const [retire, submit] = useSubmitOnce({
    mutationFn: (body: { date: string | null; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/retire`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setDate('');
    },
  });
  const [unretire, submitUnretire] = useSubmitOnce({
    mutationFn: (body: { user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/unretire`, body),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) }),
      ]);
    },
  });
  const taken = useRowAction(person.id, retire.reset);
  const takenUnretire = useRowAction(person.id, unretire.reset);

  return (
    <>
      {shown('retired') && <td data-testid="person-retired">{person.retired ? 'yes' : 'no'}</td>}
      <td data-testid="person-retired-from">{person.retiredFrom ?? ''}</td>
      <td>
        <ul>
          {(person.retirements ?? []).map((r, i) => (
            <li key={i} data-testid="person-retirement-line">
              {r.from} to {r.to}
            </li>
          ))}
        </ul>
      </td>
      <td>
        <input
          type="date"
          data-testid="person-retire-date"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            retire.reset();
          }}
        />{' '}
        <button
          type="button"
          data-testid="person-retire"
          disabled={retire.isPending}
          onClick={() => {
            taken();
            submit({ date: date.trim() || null, user });
          }}
        >
          Retire
        </button>
        <button
          type="button"
          data-testid="person-unretire"
          disabled={unretire.isPending}
          onClick={() => {
            takenUnretire();
            submitUnretire({ user });
          }}
        >
          Unretire
        </button>
        {unretire.isError && (
          <span role="alert" data-testid="person-error"> The person could not be unretired.</span>
        )}
        {retire.isError && (
          <span role="alert" data-testid="person-error"> The person could not be retired.</span>
        )}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 30,
    Component: ({ sheetId, user }: { sheetId: string; user: string }) => {
      const shown = useColumnShown(sheetId, user);
      return (
      <>
        {shown('retired') && <th>Retired</th>}
        <th>Retired from</th>
        <th>Past retirements</th>
        <th />
      </>
      );
    },
  }),
  PersonCells.fill({ order: 30, Component: PersonRetire }),
];
