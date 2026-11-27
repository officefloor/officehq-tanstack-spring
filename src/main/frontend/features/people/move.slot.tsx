import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from './people';

// List positions: up and down buttons on a person's row swap them with the one above or below.
// The top row cannot move up nor the bottom row down (refused with the row's error). The list and
// everything worked in list order follow the positions, so the whole sheet is re-read after a move.

function MoveHeads() {
  return <th>Move</th>;
}

function PersonMove({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const move = useMutation({
    mutationFn: (direction: 'up' | 'down') =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/move`, {
        direction,
        by: user,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const run = useRowAction(`person-${person.id}`, move);

  return (
    <td>
      <button type="button" data-testid="person-move-up" disabled={move.isPending} onClick={() => run('up')}>
        Up
      </button>
      <button type="button" data-testid="person-move-down" disabled={move.isPending} onClick={() => run('down')}>
        Down
      </button>
      {move.isError && <span data-testid="person-error">The person cannot move further that way.</span>}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 2, Component: MoveHeads }),
  PersonColumns.fill({ order: 2, Component: PersonMove }),
];
