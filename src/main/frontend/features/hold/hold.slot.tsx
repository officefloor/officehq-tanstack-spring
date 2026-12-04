import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { holdPerson, peopleKey } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';

// The "Hold" column of the people table: whether the person is on hold, and the button that puts
// them on hold or takes them off it. While held, their OPEN claims count in no live total.
function HoldCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [error, setError] = useState('');

  const hold = useSingleMutation({
    mutationFn: (held: boolean) => holdPerson(sheetId, person.id, held, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: () => setError(person.held ? 'The person could not be released.' : 'The person could not be held.'),
  });

  return (
    <td>
      <span data-testid="person-hold">{person.held ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending}
        onClick={() => {
          setError('');
          hold.mutate(!person.held);
        }}
      >
        {person.held ? 'Release' : 'Hold'}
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
