import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey, peoplePath } from './people';
import type { Person } from './people';
import { dueKey } from '../due/due';
import { usePersonError } from './personError';

type Direction = 'up' | 'down';

/**
 * A person's place in the list: up and down swap them with the one above or below. The top row
 * cannot move up nor the bottom row down; such a move is refused with the row's error.
 */
function MoveCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const move = useMutation({
    onSettled: once.release,
    mutationFn: (direction: Direction) =>
      postJson<Person>(`${peoplePath(sheet)}/${person.id}/move`, { user, direction }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (e, direction) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? `This person is already at the ${direction === 'up' ? 'top' : 'bottom'} of the list.`
          : 'This person could not be moved.',
      ),
  });

  const press = (direction: Direction) => {
    setError('');
    if (!once.take()) return;
    move.mutate(direction);
  };

  return (
    <td>
      <button type="button" data-testid="person-move-up" disabled={move.isPending} onClick={() => press('up')}>
        ↑
      </button>{' '}
      <button type="button" data-testid="person-move-down" disabled={move.isPending} onClick={() => press('down')}>
        ↓
      </button>
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 2, Component: () => <th>Move</th> }),
  PersonCells.fill({ order: 2, Component: MoveCell }),
];
