import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from './people';

// Merge undo: the steward who merged a person into this one undoes the last merge into them on the
// same sheet-today it was made; the merged person is back at the end of the list with the claims that
// came from them and their own aliases (patron and pool changes stay). Any later day, anyone else, or
// a person with no merge to undo is refused with the row's error.

function MergeUndoHead() {
  return <th>Undo merge</th>;
}

function PersonMergeUndo({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const undo = useMutation({
    mutationFn: () =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/merge-undo`, { by: user }),
    onSuccess: async () => {
      // the merged person comes back with their claims, and every total moves with them
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const run = useRowAction(`person-${person.id}`, undo);

  return (
    <td>
      <button type="button" data-testid="person-merge-undo" disabled={undo.isPending} onClick={() => run(undefined)}>
        Undo merge
      </button>
      {undo.isError && (
        <span data-testid="person-error">
          The merge could not be undone (only the steward who made the last merge into this person undoes it, on the
          day it was made).
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 55.5, Component: MergeUndoHead }),
  PersonColumns.fill({ order: 55.5, Component: PersonMergeUndo }),
];
