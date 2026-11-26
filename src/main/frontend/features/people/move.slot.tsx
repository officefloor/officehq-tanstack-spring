import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePersonRowAction } from './usePersonRowAction';
import { peopleKey, type PersonView } from './usePeople';

type Direction = 'up' | 'down';

function MoveHead() {
  return <th>Move</th>;
}

// The buttons that swap the person with the one above or below them in the list. The server
// refuses moving the top person up or the bottom one down; the refusal shows on the row.
function PersonMove({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const queryClient = useQueryClient();

  const move = useSingleFlightMutation({
    mutationFn: (direction: Direction) =>
      postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/move`, {
        direction,
        user,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const announce = usePersonRowAction(person.id, move.reset);

  const press = (direction: Direction) => {
    announce();
    move.reset();
    move.mutate(direction);
  };

  return (
    <td>
      <button type="button" data-testid="person-move-up" aria-label="Move up" disabled={move.isPending} onClick={() => press('up')}>
        ↑
      </button>{' '}
      <button type="button" data-testid="person-move-down" aria-label="Move down" disabled={move.isPending} onClick={() => press('down')}>
        ↓
      </button>
      {move.isError && (
        <p role="alert" data-testid="person-error">
          The person cannot move that way.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 5, Component: MoveHead }),
  PersonCells.fill({ order: 5, Component: PersonMove }),
];
