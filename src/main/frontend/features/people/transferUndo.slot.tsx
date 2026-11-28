import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from './people';

// Transfer undo: on the sheet a transfer brought a person to, a steward undoes it on the same
// sheet-today they arrived; the person goes back to the sheet they came from, by the transfer's own
// rules. Any later day, anyone else, or a person who did not arrive by transfer is refused with the
// row's error.

function TransferUndoHead() {
  return <th>Undo transfer</th>;
}

function PersonTransferUndo({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const undo = useMutation({
    mutationFn: () =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/transfer-undo`, { by: user }),
    onSuccess: async () => {
      // the person, their claims and every total leave with the undone transfer
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const run = useRowAction(`person-${person.id}`, undo);

  return (
    <td>
      <button type="button" data-testid="person-transfer-undo" disabled={undo.isPending} onClick={() => run(undefined)}>
        Undo transfer
      </button>
      {undo.isError && (
        <span data-testid="person-error">
          The transfer could not be undone (only a steward undoes it, on the day the person arrived, for a person who
          arrived by transfer, and not when the other sheet refuses them).
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 56.5, Component: TransferUndoHead }),
  PersonColumns.fill({ order: 56.5, Component: PersonTransferUndo }),
];
