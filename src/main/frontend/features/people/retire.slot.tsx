import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey } from './usePeople';
import { useRowAction } from './useRowAction';
import type { Person } from './usePeople';

/**
 * Whether a person is retired and from when, and the date and button that retire them (a blank
 * date takes the sheet's today). A retired person drops out of the list unless "show retired" is
 * on; their claims keep counting. A refused retire shows the person's error, which goes as soon as
 * the date is changed or the next action on the row is taken.
 */
function PersonRetire({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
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
  const taken = useRowAction(person.id, retire.reset);

  return (
    <>
      <td data-testid="person-retired">{person.retired ? 'yes' : 'no'}</td>
      <td data-testid="person-retired-from">{person.retiredFrom ?? ''}</td>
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
    Component: () => (
      <>
        <th>Retired</th>
        <th>Retired from</th>
        <th />
      </>
    ),
  }),
  PersonCells.fill({ order: 30, Component: PersonRetire }),
];
