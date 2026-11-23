import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { asFlag, useSearchParam } from '../../url/useSearchParam';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SHOW_RETIRED, peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';

/** The "show retired" toggle: off when the screen first opens, kept in the URL so loading a sheet
 *  leaves it as it is. */
function ShowRetired() {
  const [on, setOn] = useSearchParam(SHOW_RETIRED, asFlag);
  return (
    <p>
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={on}
          onChange={(e) => setOn(e.target.checked ? true : undefined)}
        />{' '}
        Show retired
      </label>
    </p>
  );
}

function RetiredHead() {
  return <th>Retired</th>;
}

/** Whether the person is retired and from when, and the control that retires them from a date
 *  (the sheet's today when left blank). */
function PersonRetire({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [date, setDate] = useState('');
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const retire = useMutation({
    mutationFn: (from: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/retire`, {
        user,
        from: from === '' ? null : from,
      }),
    onSuccess: async () => {
      setDate('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: () => setError('That person could not be retired.'),
  });
  return (
    <td>
      retired <span data-testid="person-retired">{person.retired ? 'yes' : 'no'}</span> from{' '}
      <span data-testid="person-retired-from">{person.retiredFrom ?? ''}</span>{' '}
      <input
        type="date"
        data-testid="person-retire-date"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-retire"
        disabled={retire.isPending}
        onClick={() => {
          act();
          const from = date.trim();
          if (from !== '' && !/^\d{4}-\d{2}-\d{2}$/.test(from)) {
            setError('Enter a date (yyyy-mm-dd).');
            return;
          }
          once(() => retire.mutateAsync(from));
        }}
      >
        Retire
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
  SheetMain.fill({ order: 9, Component: ShowRetired }),
  PeopleHead.fill({ order: 50, Component: RetiredHead }),
  PersonRow.fill({ order: 50, Component: PersonRetire }),
];
