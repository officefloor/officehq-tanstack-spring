import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';
import type { Person } from '../people/people';

function HoldHead() {
  return <th>Hold</th>;
}

/** Whether the person is on hold, and the button that puts them on hold or takes them off it.
 *  While held, their open (OPEN or PENDING) claims count in no live total. */
function PersonHold({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const hold = useMutation({
    mutationFn: (held: boolean) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/hold`, { user, held }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: () => setError(person.held ? 'That person could not be released.' : 'That person could not be held.'),
  });
  return (
    <td>
      held <span data-testid="person-hold">{person.held ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending}
        onClick={() => {
          setError('');
          once(() => hold.mutateAsync(!person.held));
        }}
      >
        {person.held ? 'Release' : 'Hold'}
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
