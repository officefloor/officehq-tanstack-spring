import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { movePerson, peopleKey } from './peopleQuery';
import type { Person } from './peopleQuery';
import { useRowError } from './rowError';

// The "Move" column of the people table: up and down buttons that swap the person with the one
// above or below in the list. The top person cannot move up nor the bottom one down.
function MoveCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [error, setError] = useRowError(person.id);

  const move = useSingleMutation({
    mutationFn: (direction: 'up' | 'down') => movePerson(sheetId, person.id, direction, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: (e, direction) =>
      setError(
        !(e instanceof HttpError && e.status === 422)
          ? 'The person could not be moved.'
          : direction === 'up'
            ? 'The top person cannot move up.'
            : 'The bottom person cannot move down.',
      ),
  });

  const press = (direction: 'up' | 'down') => {
    setError('');
    move.mutate(direction);
  };

  return (
    <td>
      <button type="button" data-testid="person-move-up" aria-label="Move up" disabled={move.isPending}
        onClick={() => press('up')}>
        ↑
      </button>{' '}
      <button type="button" data-testid="person-move-down" aria-label="Move down" disabled={move.isPending}
        onClick={() => press('down')}>
        ↓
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
  PersonColumnHeads.fill({ order: 2, Component: () => <th>Move</th> }),
  PersonColumnCells.fill({ order: 2, Component: MoveCell }),
];
