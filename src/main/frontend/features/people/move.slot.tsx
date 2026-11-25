import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { useRowAction } from './useRowAction';
import type { Person } from './usePeople';

type Direction = 'up' | 'down';

/**
 * The up and down buttons that move a person one place in the list, swapping them with the person
 * above or below. The list, the rollup lines and everything done in list order follow. The top
 * person cannot move up nor the bottom one down: refused, with the person's error, which goes as
 * soon as the next action on the row is taken.
 */
function PersonMove({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const queryClient = useQueryClient();
  const [move, submit] = useSubmitOnce({
    mutationFn: (body: { direction: Direction; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/move`, body),
    onSuccess: async () => {
      // Everything on the sheet shown in list order follows the move.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
  const taken = useRowAction(person.id, move.reset);
  const press = (direction: Direction) => {
    taken();
    submit({ direction, user });
  };

  return (
    <td>
      <button type="button" data-testid="person-move-up" disabled={move.isPending} onClick={() => press('up')}>
        Up
      </button>{' '}
      <button type="button" data-testid="person-move-down" disabled={move.isPending} onClick={() => press('down')}>
        Down
      </button>
      {move.isError && (
        <span role="alert" data-testid="person-error"> The person could not be moved.</span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 2, Component: () => <th>Move</th> }),
  PersonCells.fill({ order: 2, Component: PersonMove }),
];
