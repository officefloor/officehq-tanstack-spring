import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';
import { peopleKey, type Person } from './people';

type Direction = 'up' | 'down';

function MoveHead() {
  return <th>Move</th>;
}

// The up and down buttons: the person swaps places with the one above or below them in the list. The top person
// cannot move up nor the bottom person down; the refusal shows as the row's error.
function PersonMove({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const once = useSubmitOnce();
  const move = useMutation({
    mutationFn: (direction: Direction) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/move`, { direction }),
    onSuccess: async () => {
      // the list, and everything shown in list order, follows the new positions
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, move.reset);
  const press = (direction: Direction) =>
    once(() => {
      move.reset();
      rowActionTaken();
      return move.mutateAsync(direction);
    });

  return (
    <td>
      <button type="button" data-testid="person-move-up" disabled={move.isPending} onClick={() => press('up')}>
        Up
      </button>{' '}
      <button type="button" data-testid="person-move-down" disabled={move.isPending} onClick={() => press('down')}>
        Down
      </button>
      {move.isError && (
        <span data-testid="person-error" role="alert">
          {' '}
          {move.variables === 'up' ? 'Already at the top of the list.' : 'Already at the bottom of the list.'}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 5, Component: MoveHead }),
  PersonCells.fill({ order: 5, Component: PersonMove }),
];
